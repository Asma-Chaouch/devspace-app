
stage('Validate Deployment Credentials') {
    withCredentials([
        sshUserPrivateKey(
            credentialsId: 'devspace-deploy-ssh',
            keyFileVariable: 'SSH_KEY',
            usernameVariable: 'SSH_USER'
        )
    ]) {
        sh '''
            test -s "$SSH_KEY"
            test -r /opt/devspace/ssh/known_hosts

            echo "Deployment credentials are ready"
        '''
    }
}

stage('Checkout Infrastructure') {
    dir('infrastructure') {
        git(
            url: 'https://github.com/Asma-Chaouch/devops-cicd-portfolio.git',
            branch: 'main',
            credentialsId: 'github-infra-read',
            poll: false,
            changelog: false
        )
    }
}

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

stage('Validate Ansible Vault Access') {
    withCredentials([
        string(
            credentialsId: 'ansible-vault-password',
            variable: 'VAULT_PASSWORD'
        )
    ]) {
        sh '''
            set -eu
            set +x

            VAULT_PASSWORD_FILE=$(mktemp)

            trap 'rm -f -- "$VAULT_PASSWORD_FILE"' EXIT

            chmod 600 "$VAULT_PASSWORD_FILE"

            printf '%s\\n' "$VAULT_PASSWORD" > "$VAULT_PASSWORD_FILE"

            ansible-vault view \
                /opt/devspace/vault/vault.yaml \
                --vault-password-file "$VAULT_PASSWORD_FILE" \
                > /dev/null

            echo "Ansible Vault access validated"
        '''
    }
}

stage('Initialize Deployment Configuration') {
    dir('infrastructure/infrastructure/terraform') {
        sh '''
            set -eu

            terraform init -input=false

            bash ../../scripts/deployment/load_deployment_config.sh \
                --detect > deployment.env
        '''
    }

    env.TF_CHANGE_IN_PROGRESS = 'false'
}
