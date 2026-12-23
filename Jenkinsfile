
pipeline {
    agent {
        label 'automation'
    }

    environment {
        IMAGE_NAME = "devspace-app"
        IMAGE_TAG = "${BUILD_NUMBER}"
        TEST_CONTAINER = "devspace-test-${BUILD_NUMBER}"
        BASE_URL = "http://${TEST_CONTAINER}:80"
        APP_VERSION = "1.0.1"
        GHCR_IMAGE = "ghcr.io/asma-chaouch/${IMAGE_NAME}"
    }

    options {
        timestamps()
        disableConcurrentBuilds()
        timeout(time: 90, unit: 'MINUTES')
        skipDefaultCheckout()
    }

    parameters {
        choice(
            name: 'DEPLOYMENT_MODE',
            choices: ['blue_green', 'simple'],
            description: 'Select the application deployment strategy'
        )
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Application CI') {
            steps {
                script {
                    load 'jenkins/ci.groovy'
                }
            }
        }

        stage('Application CD') {
            environment {
                AWS_SHARED_CREDENTIALS_FILE = credentials('aws-lab-credentials')
                AWS_DEFAULT_REGION = 'us-east-1'
                TFVARS_FILE = credentials('terraform-tfvars')
            }

            stages {
                stage('CD: Prepare Deployment') {
                    steps {
                        script {
                            load 'jenkins/cd.groovy'
                        }
                    }
                }

                stage('CD: Simple Deployment') {
                    when {
                        expression {
                            params.DEPLOYMENT_MODE == 'simple'
                        }
                    }

                    steps {
                        script {
                            load 'jenkins/simple_deployment.groovy'
                        }
                    }
                }

                stage('CD: Blue/Green Deployment') {
                    when {
                        expression {
                            params.DEPLOYMENT_MODE == 'blue_green'
                        }
                    }

                    steps {
                        script {
                            load 'jenkins/blue_green_deployment.groovy'
                            error('Simulated deployment failure')
                        }
                    }

                    post {
                        failure {
                            script {
                                load 'jenkins/rollback.groovy'
                                echo 'Rollback completed successfully. Previous application version restored.'
                            }
                        }

                        aborted {
                            echo 'Deployment interrupted. Verify Terraform state, target groups and traffic routing before recovery.'
                        }
                    }
                }

                stage('CD: Blue/Green Cleanup') {
                    when {
                        expression {
                            params.DEPLOYMENT_MODE == 'blue_green'
                        }
                    }

                    steps {
                        script {
                            load 'jenkins/cleanup.groovy'
                        }
                    }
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
            echo 'Pipeline completed successfully.'
        }

        failure {
            echo 'Pipeline failed.'
        }
    }
}
