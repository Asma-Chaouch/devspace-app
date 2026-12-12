pipeline {
    agent {
        label 'automation'
    }

    environment {
        IMAGE_NAME = "devspace-app"
        IMAGE_TAG = "${BUILD_NUMBER}"
        TEST_CONTAINER = "devspace-test-${BUILD_NUMBER}"
        BASE_URL = "http://${TEST_CONTAINER}:80"
        APP_VERSION = "1.0.0"
        GHCR_IMAGE = "ghcr.io/asma-chaouch/${IMAGE_NAME}"
    }

    options {
        timestamps()
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
        skipDefaultCheckout()
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Test: Secret Scanning') {
            steps {
                sh '''
                    docker compose -f tests/compose.yaml \
                        run --rm gitleaks-test
                '''
            }
        }

        stage('Test: Static Analysis') {
            steps {
                withCredentials([
                    string(
                        credentialsId: 'sonar-analysis-token',
                        variable: 'SONAR_TOKEN'
                    )
                ]) {
                    sh '''
                        docker compose -f tests/compose.yaml \
                            run --rm -e SONAR_TOKEN sonar-scanner-test
                    '''
                }
            }
        }

        stage('Build: Docker Image') {
            steps {
                sh '''
                    docker build -t "${IMAGE_NAME}:${IMAGE_TAG}" .
                '''
            }
        }

        stage('Test: Image Vulnerability Scan') {
            steps {
                sh '''
                    docker compose -f tests/compose.yaml \
                        run --rm trivy-test "${IMAGE_NAME}:${IMAGE_TAG}"
                '''
            }
        }

        stage('Run: Docker Container') {
            steps {
                sh '''
                    docker run -d \
                        --name "${TEST_CONTAINER}" \
                        --network devspace-ci \
                        "${IMAGE_NAME}:${IMAGE_TAG}"
                '''
            }
        }

        stage('Wait: Application Readiness') {
            steps {
                sh '''
                    curl --fail --silent --show-error \
                        --retry 10 \
                        --retry-delay 2 \
                        --retry-all-errors \
                        --max-time 5 \
                        "${BASE_URL}/health"
                '''
            }
        }

        stage('Test: Smoke') {
            steps {
                sh '''
                    bash tests/smoke_test.sh \
                        "${BASE_URL}" "${APP_VERSION}"
                '''
            }
        }

        stage('Test: Integration') {
            steps {
                sh '''
                    bash tests/integration_test.sh "${BASE_URL}"
                '''
            }
        }

        stage('GHCR: Push Image') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'ghcr-push',
                        usernameVariable: 'GHCR_USERNAME',
                        passwordVariable: 'GHCR_TOKEN'
                    )
                ]) {
                    sh '''
                        set +x

                        DOCKER_CONFIG=$(mktemp -d)
                        export DOCKER_CONFIG

                        trap 'rm -rf -- "$DOCKER_CONFIG"' EXIT

                        printf '%s' "$GHCR_TOKEN" | \
                            docker login ghcr.io \
                                --username "$GHCR_USERNAME" \
                                --password-stdin

                        docker tag \
                            "${IMAGE_NAME}:${IMAGE_TAG}" \
                            "${GHCR_IMAGE}:${IMAGE_TAG}"

                        docker push "${GHCR_IMAGE}:${IMAGE_TAG}"
                    '''
                }
            }
        }
        stage('Validate Deployment Credentials') {
            steps {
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
        }
        stage('Checkout Infrastructure') {
            steps {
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
        }
        stage('Validate Ansible Vault Access') {
            steps {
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
        }
        stage('CD: Deploy Application') {
            steps {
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
                                -i /opt/devspace/inventory/inventory.ini \
                                --limit vm-web \
                                -e "ansible_user=${SSH_USER}" \
                                -e "ansible_ssh_private_key_file=${SSH_KEY}" \
                                --vault-password-file "$VAULT_PASSWORD_FILE" \
                                --ssh-common-args="-o UserKnownHostsFile=/opt/devspace/ssh/known_hosts -o StrictHostKeyChecking=yes" \
                                -e "deployment_vault_file=/opt/devspace/vault/vault.yaml" \
                                -e "app_image_tag=${IMAGE_TAG}"
                                
                        '''
                    }
                }
            }
        }
        stage('CD: Smoke Test') {
            steps {
                sh '''
                    set -eu

                    ALB_DNS=$(ansible-inventory \
                        -i /opt/devspace/inventory/inventory.ini \
                        --host vm-web | python3 -c 'import json, sys; print(json.load(sys.stdin)["alb_dns_name"])')

                    test -n "$ALB_DNS"

                    echo "Running smoke tests through ALB: $ALB_DNS"

                    bash tests/smoke_test.sh "http://${ALB_DNS}" "${APP_VERSION}"
                '''
            }
        }

        
    }

    post {
        always {
            echo 'Cleaning up CI resources...'

            sh '''
                docker rm -f "${TEST_CONTAINER}" || true

                docker image rm "${GHCR_IMAGE}:${IMAGE_TAG}" || true

                docker image rm "${IMAGE_NAME}:${IMAGE_TAG}" || true
            '''
        }

        success {
            echo 'Application CI pipeline completed successfully.'
        }

        failure {
            echo 'Application CI pipeline failed.'
        }

        aborted {
            echo 'Application CI pipeline aborted.'
        }
    }
}