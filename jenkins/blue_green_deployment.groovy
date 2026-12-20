
def app = load 'jenkins/application_deployment.groovy'
def tg = load 'jenkins/target_group.groovy'
def infra = load 'jenkins/infrastructure_deployment.groovy'
def monitor = load 'jenkins/monitoring.groovy'

def active = sh(
    script: '''
        set -eu
        . infrastructure/infrastructure/terraform/deployment.env
        printf '%s' "$ACTIVE_INSTANCE"
    ''',
    returnStdout: true
).trim()

def target = sh(
    script: '''
        set -eu
        . infrastructure/infrastructure/terraform/deployment.env
        printf '%s' "$INACTIVE_INSTANCE"
    ''',
    returnStdout: true
).trim()

stage('Prepare Terraform Public Keys') {
    withCredentials([
        file(
            credentialsId: 'terraform-public-keys',
            variable: 'TF_PUBLIC_KEYS'
        )
    ]) {
        dir('infrastructure/infrastructure/terraform') {
            sh '''
                set -eu
                mkdir -p keys
                tar -xzf "$TF_PUBLIC_KEYS" -C keys
            '''
        }
    }
}

stage('CD: Register Active Instance in Green Target Group') {
    tg.registerInstance(active, 'green')
    tg.validateTargetGroup(active, 'green')
}


stage('CD: Switch Traffic to Green') {
    infra.switchTraffic(0, 100, 'switch-to-green.tfplan')
}


stage('CD: Provision New Blue EC2 Instance') {

    def provisionedInstances = dir('infrastructure/infrastructure/terraform') {
        sh(
            returnStdout: true,
            script: '''
                set -eu

                . ./deployment.env

                jq -cn \
                    --arg active "$ACTIVE_INSTANCE" \
                    --arg inactive "$INACTIVE_INSTANCE" \
                    '[$active, $inactive]'
            '''
        ).trim()
    }

    infra.applyDeploymentChange(
        "provisioned_instances=${provisionedInstances}",
        'provision-candidate.tfplan'
    )

    echo "Candidate instance provisioned successfully."
}


stage('CD: Deregister Old Instance from Blue Target Group') {
    tg.deregisterInstance(active, 'blue')
    tg.validateTargetGroup(active, 'blue', 'target-deregistered')
    tg.validateTargetGroup(active, 'green')
}


stage('CD: Register New Instance in Blue Target Group') {
    tg.registerInstance(target, 'blue')
}


stage('CD: Prepare Blue SSH and Ansible Inventory') {
    sh 'bash infrastructure/scripts/deployment/blue_instance_deployment.sh'
}


stage('CD: Configure Blue Instance with Ansible') {
    withCredentials([
        sshUserPrivateKey(
            credentialsId: 'devspace-deploy-ssh',
            keyFileVariable: 'SSH_KEY',
            usernameVariable: 'SSH_USER'
        )
    ]) {
        dir('infrastructure/configuration/ansible') {
            sh '''
                set -eu
                set +x

                . ../../infrastructure/terraform/deployment.env

                ansible-playbook site.yaml \
                    -i inventory.ini \
                    --limit "vm-${INACTIVE_INSTANCE}" \
                    -e "ansible_user=${SSH_USER}" \
                    -e "ansible_ssh_private_key_file=${SSH_KEY}" \
                    --ssh-common-args="-o UserKnownHostsFile=$PWD/blue_known_hosts -o StrictHostKeyChecking=accept-new -o IdentitiesOnly=yes"
            '''
        }
    }
}

stage('CD: Refresh Monitoring Targets') {
    monitor.refreshTargets()
}

stage('CD: Deploy Application') {
    app.deployApplication(
        target,
        'inventory.ini',
        'blue_known_hosts'
    )
}


stage('CD: Validate Blue Target Group') {
    tg.validateTargetGroup(target, 'blue')
}


stage('CD: Switch Traffic to Blue') {
    infra.switchTraffic(100, 0, 'switch-to-blue.tfplan')
}


stage('CD: Smoke Test via ALB') {
    app.smokeTest()
}


stage('CD: Monitor New Version During Rollback Window') {

    for (int i = 1; i <= 4; i++) {

        echo "Observation check ${i}/4"

        sleep time: 15, unit: 'SECONDS'

        tg.validateTargetGroup(target, 'blue')

        app.smokeTest()
    }

    echo "Observation window completed successfully."
}


