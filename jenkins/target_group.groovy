
def validateTargetGroup(targetInstance, targetGroup, waiter = 'target-in-service') {

    withEnv([
        "TARGET_INSTANCE=${targetInstance}",
        "TARGET_GROUP=${targetGroup}",
        "WAITER=${waiter}"
    ]) {
        dir('infrastructure/infrastructure/terraform') {
            sh '''
                set -eu

                TARGET_GROUP_ARNS=$(terraform output -json target_group_arn)

                WEB_INSTANCE_IDS=$(terraform output -json web_instance_ids)

                TG_ARN=$(printf '%s' "$TARGET_GROUP_ARNS" \
                    | jq -er --arg tg "$TARGET_GROUP" '.[$tg]')

                TARGET_INSTANCE_ID=$(printf '%s' "$WEB_INSTANCE_IDS" \
                    | jq -er --arg instance "$TARGET_INSTANCE" '.[$instance]')

                test -n "$TG_ARN"
                test -n "$TARGET_INSTANCE_ID"

                aws elbv2 wait "$WAITER" \
                    --target-group-arn "$TG_ARN" \
                    --targets Id="$TARGET_INSTANCE_ID",Port=80

                echo "Validation successful: $TARGET_INSTANCE in $TARGET_GROUP ($WAITER)"
            '''
        }
    }
}


def registerInstance(targetInstance, targetGroup) {

    withEnv([
        "TARGET_INSTANCE=${targetInstance}",
        "TARGET_GROUP=${targetGroup}"
    ]) {
        def targetGroups = dir('infrastructure/infrastructure/terraform') {
            sh(
                returnStdout: true,
                script: '''
                    set -eu

                    jq -ce \
                        --arg instance "$TARGET_INSTANCE" \
                        --arg tg "$TARGET_GROUP" \
                        '
                        if ($tg != "blue" and $tg != "green")
                        then error("Invalid target group")

                        elif (.provisioned_instances | index($instance)) == null
                        then error("Instance is not provisioned")

                        else
                            .target_group_instances |
                            if .[$tg] == null or .[$tg] == $instance
                            then .[$tg] = $instance
                            else error("Target Group already occupied")
                            end
                        end
                        ' deployment.tfvars.json
                '''
            ).trim()
        }

        def infra = load 'jenkins/infrastructure_deployment.groovy'

        infra.applyDeploymentChange(
            "target_group_instances=${targetGroups}",
            'register-instance.tfplan'
        )

        echo "${targetInstance} registered in ${targetGroup}."
    }
}


def deregisterInstance(targetInstance, targetGroup) {

    withEnv([
        "TARGET_INSTANCE=${targetInstance}",
        "TARGET_GROUP=${targetGroup}"
    ]) {
        def targetGroups = dir('infrastructure/infrastructure/terraform') {
            sh(
                returnStdout: true,
                script: '''
                    set -eu

                    jq -ce \
                        --arg tg "$TARGET_GROUP" \
                        --arg instance "$TARGET_INSTANCE" \
                        '
                        if ($tg != "blue" and $tg != "green")
                        then error("Invalid target group")

                        elif .traffic_weight[$tg] != 0
                        then error("Target Group traffic weight is not zero")

                        elif .target_group_instances[$tg] != $instance
                        then error("Unexpected target instance")

                        else
                            .target_group_instances |
                            del(.[$tg])
                        end
                        ' deployment.tfvars.json
                '''
            ).trim()
        }

        def infra = load 'jenkins/infrastructure_deployment.groovy'

        infra.applyDeploymentChange(
            "target_group_instances=${targetGroups}",
            'deregister-instance.tfplan'
        )

        echo "${targetInstance} deregistered from ${targetGroup}."
    }
}


return this
