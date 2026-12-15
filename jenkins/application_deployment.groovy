
def deployApplication(targetInstance, inventoryFile, knownHostsFile) {

    withEnv([
        "TARGET_INSTANCE=${targetInstance}",
        "INVENTORY_FILE=${inventoryFile}",
        "KNOWN_HOSTS_FILE=${knownHostsFile}"
    ]) {
        withCredentials([
            sshUserPrivateKey(
                credentialsId: 'devspace-deploy-ssh',
                keyFileVariable: 'SSH_KEY',
                usernameVariable: 'SSH_USER'
            ),
            string(
                credentialsId: 'ansible-vault-password',
                variable: 'VAULT_PASSWORD'
            )
        ]) {
            dir('infrastructure/configuration/ansible') {
                sh '''
                    set -eu
                    set +x

                    VAULT_PASSWORD_FILE=$(mktemp)

                    trap 'rm -f -- "$VAULT_PASSWORD_FILE"' EXIT

                    chmod 600 "$VAULT_PASSWORD_FILE"

                    printf '%s\\n' "$VAULT_PASSWORD" > "$VAULT_PASSWORD_FILE"

                    ansible-playbook deploy.yaml \
                        -i "$INVENTORY_FILE" \
                        --limit "vm-${TARGET_INSTANCE}" \
                        -e "ansible_user=${SSH_USER}" \
                        -e "ansible_ssh_private_key_file=${SSH_KEY}" \
                        --vault-password-file "$VAULT_PASSWORD_FILE" \
                        --ssh-common-args="-o UserKnownHostsFile=$KNOWN_HOSTS_FILE -o StrictHostKeyChecking=yes -o IdentitiesOnly=yes" \
                        -e "deployment_vault_file=/opt/devspace/vault/vault.yaml" \
                        -e "app_image_tag=${IMAGE_TAG}"
                '''
            }
        }
    }
}


def smokeTest() {

    sh '''
        set -eu

        ALB_DNS=$(terraform \
            -chdir=infrastructure/infrastructure/terraform \
            output -raw alb_dns_name)

        test -n "$ALB_DNS"

        echo "Running smoke tests through ALB: $ALB_DNS"

        bash tests/smoke_test.sh "http://${ALB_DNS}" "${APP_VERSION}"
    '''
}

return this
