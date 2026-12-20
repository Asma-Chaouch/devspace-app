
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


stage('CD: Deregister Old Instance from Green Target Group') {
    tg.validateTargetGroup(target, 'blue')
    tg.deregisterInstance(active, 'green')
    tg.validateTargetGroup(active, 'green', 'target-deregistered')
}

stage('CD: Destroy Old Green EC2 Instance') {
    infra.destroyInstance(active)
}

stage('CD: Refresh Monitoring Targets After Cleanup') {
    monitor.refreshTargets()
}
