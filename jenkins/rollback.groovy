
def tg = load 'jenkins/target_group.groovy'
def infra = load 'jenkins/infrastructure_deployment.groovy'
def monitor = load 'jenkins/monitoring.groovy'

def state = sh(returnStdout: true, script: '''
    set -eu
    cd infrastructure/infrastructure/terraform
    . ./deployment.env

    printf '%s\\n' "$ACTIVE_INSTANCE" "$INACTIVE_INSTANCE"

    jq -r --arg target "$INACTIVE_INSTANCE" \
        '.target_group_instances.blue,
         .target_group_instances.green,
         .traffic_weight.blue,
         (.provisioned_instances | index($target) != null)' \
        deployment.tfvars.json
''').trim().split('\n')

def active = state[0]
def target = state[1]
def blue = state[2]
def green = state[3]
def blueWeight = state[4]
def candidateExists = state[5] == 'true'

stage('Rollback: Restore Traffic to Green') {
    if (blue != active) {
        tg.validateTargetGroup(active, 'green')
        if (blueWeight != '0') {
            infra.switchTraffic(0, 100, 'rollback-to-green.tfplan')
        }
    }
}

stage('Rollback: Restore Previous Version in Blue') {
    if (blue == target) {
        tg.deregisterInstance(target, 'blue')
        tg.validateTargetGroup(target, 'blue', 'target-deregistered')
    }
    if (blue != active) {
        tg.registerInstance(active, 'blue')
    }
    tg.validateTargetGroup(active, 'blue')
    infra.switchTraffic(100, 0, 'rollback-to-blue.tfplan')
}

stage('Rollback: Verify Application') {
    sh '''
        ALB_DNS=$(terraform -chdir=infrastructure/infrastructure/terraform output -raw alb_dns_name) || exit 1
        curl -fsS --max-time 5 "http://${ALB_DNS}/health"
    '''
}

stage('Rollback: Cleanup') {
    if (green == active) {
        tg.deregisterInstance(active, 'green')
        tg.validateTargetGroup(active, 'green', 'target-deregistered')
    }
    if (candidateExists) {
        tg.validateTargetGroup(target, 'blue', 'target-deregistered')
        infra.destroyInstance(target)
    }
}

stage('Rollback: Refresh Monitoring Targets') {
    monitor.refreshTargets()
}
