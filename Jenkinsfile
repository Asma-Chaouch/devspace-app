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