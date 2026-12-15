
stage('Test: Secret Scanning') {
    sh '''
        docker compose -f tests/compose.yaml \
            run --rm gitleaks-test
    '''
}

stage('Test: Static Analysis') {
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

stage('Build: Docker Image') {
    sh '''
        docker build -t "${IMAGE_NAME}:${IMAGE_TAG}" .
    '''
}

stage('Test: Image Vulnerability Scan') {
    sh '''
        docker compose -f tests/compose.yaml \
            run --rm trivy-test "${IMAGE_NAME}:${IMAGE_TAG}"
    '''
}

stage('Run: Docker Container') {
    sh '''
        docker run -d \
            --name "${TEST_CONTAINER}" \
            --network devspace-ci \
            "${IMAGE_NAME}:${IMAGE_TAG}"
    '''
}

stage('Wait: Application Readiness') {
    sh '''
        curl --fail --silent --show-error \
            --retry 10 \
            --retry-delay 2 \
            --retry-all-errors \
            --max-time 5 \
            "${BASE_URL}/health"
    '''
}

stage('Test: Smoke') {
    sh '''
        bash tests/smoke_test.sh "${BASE_URL}" "${APP_VERSION}"
    '''
}

stage('Test: Integration') {
    sh '''
        bash tests/integration_test.sh "${BASE_URL}"
    '''
}

stage('GHCR: Push Image') {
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
                docker login ghcr.io --username "$GHCR_USERNAME" --password-stdin

            docker tag \
                "${IMAGE_NAME}:${IMAGE_TAG}" \
                "${GHCR_IMAGE}:${IMAGE_TAG}"

            docker push "${GHCR_IMAGE}:${IMAGE_TAG}"
        '''
    }
}
