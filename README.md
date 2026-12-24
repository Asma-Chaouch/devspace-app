# DevSpace App — Automated CI/CD and Blue/Green Deployment

DevSpace App is based on the sample portfolio application provided in the KodeKloud hands-on lab, personalized to present my Cloud, DevOps and Kubernetes projects. The focus of this project is the implementation of an automated CI/CD pipeline on AWS.

The infrastructure and the self-hosted Jenkins platform are managed in the separate [devops-cicd-portfolio repository](https://github.com/Asma-Chaouch/devops-cicd-portfolio).

## 1. CI/CD workflow

![DevSpace application CI/CD workflow](docs/cicd-workflow.png)


Jenkins orchestrates the pipeline on a dedicated automation agent. The first deployment is triggered manually using the `simple` parameter. Subsequent pushes to `main` trigger the pipeline through a GitHub webhook, using `blue_green` by default. A failure in the Blue/Green deployment stage triggers the rollback path; CI test failures stop deployment.

## 2. Continuous integration

| Stage | Purpose |
| --- | --- |
| Checkout | Retrieve application source code from GitHub |
| Gitleaks | Detect secrets in the Git repository |
| SonarQube | Analyze code quality and enforce the quality gate |
| Docker build | Build the Nginx application image |
| Trivy | Scan the image and fail on HIGH or CRITICAL vulnerabilities |
| Readiness | Start a temporary test container and wait for `/health` |
| Smoke tests | Verify the homepage, health and application version |
| Integration tests | Verify static assets, content types and 404 handling |
| GHCR | Publish the tested Docker image with the Jenkins build number as its tag |


The application exposes `/health` and `/version`. The application version in [nginx.conf](nginx.conf) must match `APP_VERSION` in [Jenkinsfile](Jenkinsfile); the Docker image tag is the Jenkins build number.

## 3. Continuous deployment

Jenkins retrieves the infrastructure repository and detects the current deployment state from Terraform outputs.

### Simple deployment

Ansible deploys the tested Docker image on the existing web EC2 instance. Jenkins waits for the Blue target group to become healthy and runs smoke tests through the ALB. This mode is used for the first deployment.

### Blue/Green deployment

By default, the active instance is registered in the Blue target group and receives all traffic. During a Blue/Green deployment, the active instance is registered in Green and validated before traffic is switched to Green.

Terraform provisions a new EC2 instance and registers it in Blue. Ansible configures the new instance and deploys the new application image. Once Blue is healthy, traffic is switched back to Blue.

After successful smoke tests and a short observation window, the previous instance is deregistered from Green and destroyed. Only one application instance remains running after a successful release.

### Rollback

If the Blue/Green deployment fails before cleanup, Jenkins attempts to restore traffic to the previous healthy version, restores the Blue target group and removes the failed candidate.

To test rollback, add the following instruction immediately after the Blue/Green deployment script in the Jenkinsfile:

```groovy
error('Simulated deployment failure')
```

The build is expected to fail while the rollback restores the previous release. Remove this instruction after testing to allow normal releases.

## 4. Monitoring

Monitoring is dynamic: Prometheus targets are automatically updated when a candidate EC2 instance is provisioned and after cleanup or rollback. Grafana dashboards and monitoring results are documented in the [infrastructure repository](https://github.com/Asma-Chaouch/devops-cicd-portfolio#6-monitoring-and-observability).

## 5. Pipeline execution results

The initial deployment, Blue/Green deployment and rollback were tested in the KodeKloud AWS lab. Jenkins Stage View reported approximate full-run times of **3 min 38 s** for the initial deployment (build #2) and **47 min 9 s** for Blue/Green (build #3) in this lab session. These durations include the CI stages and vary with EC2 provisioning, target-group health checks and deregistration.

### Continuous integration

Secret scanning, static analysis, Docker build, vulnerability scanning, smoke and integration tests, and image publication to GHCR completed successfully.

![Successful application CI stages](docs/jenkins/ci-stages.png)

### Initial deployment — Simple

The image was deployed to the existing EC2 instance. Blue target group validation and the smoke test through the ALB passed; the Blue/Green stages were skipped.

![Successful initial deployment](docs/jenkins/simple-deployment.png)

### Automated Blue/Green deployment

**1. Prepare deployment:** validate credentials, retrieve the infrastructure repository, validate Ansible Vault access and initialize deployment configuration.

![Blue/Green deployment preparation](docs/jenkins/blue-green-prepare.png)

**2. Provision and configure:** switch the existing release to Green, provision the new EC2 instance, update target registrations, configure the candidate with Ansible and refresh monitoring targets.

![Blue/Green traffic switch and candidate provisioning](docs/jenkins/blue-green-provision.png)

**3. Validate and clean up:** deploy the new image, validate Blue, switch traffic, run smoke tests and observe the new release during the rollback window. After successful validation, remove the previous EC2 instance and refresh monitoring targets.

![Successful Blue/Green validation and cleanup](docs/jenkins/blue-green-validation-cleanup.png)

The default target-group deregistration delay is retained because modifying target-group attributes is restricted in the lab.

### Rollback test

In a separate test, a simulated deployment failure triggered the automated rollback. Jenkins restored traffic to Green, restored the previous release in Blue, verified application health, cleaned up the failed candidate and refreshed monitoring targets.

![Successful rollback stages after a simulated deployment failure](docs/jenkins/blue-green-rollback.png)

All rollback-specific stages completed successfully. The overall build is marked as failed because of the intentional error; the normal release-cleanup stage is marked failed in this test.

### Deployed application

The personalized portfolio is accessible through the AWS Application Load Balancer.

![DevSpace portfolio served through the AWS ALB](docs/jenkins/deployed-portfolio.png)

## 6. Repository structure

```text
.
├── devspace/
│   ├── index.html                    # Portfolio page
│   ├── config.js                     # Personal information and content
│   ├── script.js                     # Frontend interactions
│   └── style.css                     # Application styles
├── jenkins/
│   ├── ci.groovy                     # Build, scan, test and publish the image
│   ├── cd.groovy                     # Prepare deployment and detect active instance
│   ├── simple_deployment.groovy      # Deploy to the initial EC2 instance
│   ├── blue_green_deployment.groovy  # Provision, deploy and switch traffic
│   ├── infrastructure_deployment.groovy # Apply Terraform deployment changes
│   ├── application_deployment.groovy # Run Ansible deployment and ALB smoke tests
│   ├── target_group.groovy           # Manage target registration and health checks
│   ├── monitoring.groovy             # Refresh Prometheus targets
│   ├── cleanup.groovy                # Remove the previous instance after success
│   └── rollback.groovy               # Restore the previous release after failure
├── tests/
│   ├── compose.yaml                  # Configure containerized scanning tools
│   ├── smoke_test.sh                 # Verify HTTP, health and version
│   └── integration_test.sh           # Test static assets and HTTP behavior
├── docs/
│   ├── cicd-workflow.drawio           # Editable CI/CD workflow diagram
│   ├── cicd-workflow.svg              # Workflow diagram for GitHub
│   └── jenkins/                      # Pipeline and application screenshots
├── Dockerfile                        # Build the Nginx container image
├── nginx.conf                        # Configure HTTP serving and health endpoints
├── sonar-project.properties          # Configure analysis and quality gate
├── Jenkinsfile                       # Define the complete CI/CD pipeline
└── README.md                         # Application and pipeline documentation
```

## 7. Getting started

1. Initialize the AWS infrastructure and Jenkins platform using the [infrastructure repository](https://github.com/Asma-Chaouch/devops-cicd-portfolio).
2. Open Jenkins at `http://localhost:8080` and add the temporary AWS lab credentials as a **Secret file** with ID `aws-lab-credentials`. This manual step is specific to the temporary lab environment; an IAM role attached to the Jenkins agent EC2 instance is preferable in a standard AWS deployment.
3. Configure a GitHub push webhook with URL `http://<ALB_DNS_NAME>/github-webhook/`, content type `application/json` and the webhook secret defined in Ansible Vault.
4. Run the first deployment in the `devspace-app-ci` job using `DEPLOYMENT_MODE=simple`. Subsequent pushes to `main` trigger Blue/Green deployment automatically.
5. Access the application at `http://<ALB_DNS_NAME>`.

## 8. References

- [DevSpace infrastructure repository](https://github.com/Asma-Chaouch/devops-cicd-portfolio)
- KodeKloud hands-on lab — **Build a CI/CD Pipeline From Scratch**
- KodeKloud hands-on lab — **Blue-Green Deployment**
