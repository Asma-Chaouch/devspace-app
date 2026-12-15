
def app = load 'jenkins/application_deployment.groovy'
def tg = load 'jenkins/target_group.groovy'

def target = sh(
    script: '''
        set -eu
        . infrastructure/infrastructure/terraform/deployment.env
        printf '%s' "$ACTIVE_INSTANCE"
    ''',
    returnStdout: true
).trim()


stage('CD: Deploy Application') {
    app.deployApplication(
        target,
        '/opt/devspace/inventory/inventory.ini',
        '/opt/devspace/ssh/known_hosts'
    )
}


stage('CD: Validate Blue Target Group') {
    tg.validateTargetGroup(target, 'blue')
}


stage('CD: Smoke Test via ALB') {
    app.smokeTest()
}
