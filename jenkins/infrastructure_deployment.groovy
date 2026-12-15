
def applyDeploymentChange(variableOverride, planFile) {

    env.TF_CHANGE_IN_PROGRESS = 'true'

    withEnv([
        "VARIABLE_OVERRIDE=${variableOverride}",
        "PLAN_FILE=${planFile}"
    ]) {
        dir('infrastructure/infrastructure/terraform') {
            sh '''
                set -eu
                umask 077

                trap 'rm -f -- "$PLAN_FILE"' EXIT

                terraform plan \
                    -input=false \
                    -var-file="$TFVARS_FILE" \
                    -var-file="deployment.tfvars.json" \
                    -var="$VARIABLE_OVERRIDE" \
                    -out="$PLAN_FILE"

                terraform apply -input=false "$PLAN_FILE"

                bash ../../scripts/deployment/load_deployment_config.sh
            '''
        }
    }

    env.TF_CHANGE_IN_PROGRESS = 'false'
}


def destroyInstance(targetInstance) {

    withEnv([
        "TARGET_INSTANCE=${targetInstance}"
    ]) {
        def provisionedInstances = dir('infrastructure/infrastructure/terraform') {
            sh(
                returnStdout: true,
                script: '''
                    set -eu

                    jq -ce \
                        --arg instance "$TARGET_INSTANCE" \
                        '
                        if (.target_group_instances | type) != "object"
                        then error("Invalid target group configuration")
                        elif (.provisioned_instances | type) != "array"
                        then error("Invalid provisioned instances configuration")
                        elif (.target_group_instances |
                              [.[] | select(. == $instance)] |
                              length) > 0
                        then error("Cannot destroy a registered instance")
                        else
                            .provisioned_instances |
                            map(select(. != $instance))
                        end
                        ' deployment.tfvars.json
                '''
            ).trim()
        }

        applyDeploymentChange(
            "provisioned_instances=${provisionedInstances}",
            'destroy-instance.tfplan'
        )

        echo "Instance ${targetInstance} removed from provisioned instances."
    }
}


def switchTraffic(blueWeight, greenWeight, planFile) {

    withEnv([
        "BLUE_WEIGHT=${blueWeight}",
        "GREEN_WEIGHT=${greenWeight}"
    ]) {
        dir('infrastructure/infrastructure/terraform') {
            sh '''
                set -eu

                jq -e \
                    --argjson blue "$BLUE_WEIGHT" \
                    --argjson green "$GREEN_WEIGHT" \
                    '
                    ($blue >= 0 and $blue <= 100) and
                    ($green >= 0 and $green <= 100) and
                    ($blue + $green == 100) and
                    ($blue == 0 or .target_group_instances.blue != null) and
                    ($green == 0 or .target_group_instances.green != null)
                    ' deployment.tfvars.json > /dev/null
            '''
        }

        applyDeploymentChange(
            "traffic_weight={blue=${blueWeight},green=${greenWeight}}",
            planFile
        )

        echo "Traffic switched: Blue ${blueWeight}%, Green ${greenWeight}%"
    }
}

return this
