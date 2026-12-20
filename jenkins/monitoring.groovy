def refreshTargets() {
     catchError(
        buildResult: 'SUCCESS',
        stageResult: 'UNSTABLE',
        catchInterruptions: false,
        message: 'Monitoring target synchronization failed'
    ) {

        sh '''
            set -eu

            bash infrastructure/scripts/monitoring/generate_monitoring_targets.sh

            bash infrastructure/scripts/infrastructure_configuration/generate_inventory.sh
        '''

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

                        touch monitoring_known_hosts
                        chmod 600 monitoring_known_hosts

                        ansible-playbook monitoring_targets.yaml \
                            -i inventory.ini \
                            --limit monitoring \
                            -e "ansible_user=${SSH_USER}" \
                            -e "ansible_ssh_private_key_file=${SSH_KEY}" \
                            --ssh-common-args="-o UserKnownHostsFile=$PWD/monitoring_known_hosts -o StrictHostKeyChecking=accept-new -o IdentitiesOnly=yes"
                        
                        echo "Monitoring targets refreshed successfully."
                    '''
                }
            }
    }

    
} 

return this