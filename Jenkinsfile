pipeline {
    agent none

    environment {
        IMAGE_COMPONENTS = 'discovery-service gateway-service user-service product-service media-service order-service frontend'
    }

    options {
        timeout(time: 60, unit: 'MINUTES')
        disableConcurrentBuilds(abortPrevious: env.BRANCH_NAME != 'main')
        buildDiscarder(logRotator(numToKeepStr: '10'))
        skipDefaultCheckout(true)
    }

    triggers {
        cron(env.BRANCH_NAME == 'main' ? 'TZ=Africa/Casablanca\n0 3 1 * *' : '')
    }

    stages {
        stage('Build and analyze') {
            agent { label 'arm64' }
            stages {
                stage('Checkout') {
                    steps {
                        deleteDir()
                        checkout scm
                        script {
                            env.VERIFIED_COMMIT = sh(script: 'git rev-parse HEAD', returnStdout: true).trim()
                            env.IMAGE_TAG = env.VERIFIED_COMMIT.take(12)
                            env.DEPLOY_TARGET = env.APP_DOMAIN
                            env.SOURCE_URL = scm.userRemoteConfigs[0].url.replaceFirst(/\.git$/, '')
                        }
                    }
                }
                stage('Build and test') {
                    steps { sh 'make verify' }
                    post {
                        always {
                            junit testResults: 'backend/*/target/surefire-reports/TEST-*.xml,frontend/reports/junit/*.xml',
                                allowEmptyResults: true
                        }
                    }
                }
                stage('SonarQube analysis') {
                    steps {
                        script {
                            withSonarQubeEnv('sonarqube') {
                                sh '''
                                    set +x
                                    set -eu
                                    export SONAR_TOKEN="$SONAR_AUTH_TOKEN"
                                    if [ -n "${CHANGE_ID:-}" ]; then
                                        pr_head_commit=$(git rev-parse --verify 'ORIG_HEAD^{commit}')
                                        sonar-scanner -Dsonar.java.jdkHome="$JAVA_HOME" \
                                            -Dsonar.pullrequest.key="$CHANGE_ID" \
                                            -Dsonar.pullrequest.branch="$CHANGE_BRANCH" \
                                            -Dsonar.pullrequest.base="$CHANGE_TARGET" \
                                            -Dsonar.scm.revision="$pr_head_commit"
                                    else
                                        sonar-scanner -Dsonar.java.jdkHome="$JAVA_HOME" \
                                            -Dsonar.branch.name="$BRANCH_NAME" \
                                            -Dsonar.scm.revision="$VERIFIED_COMMIT"
                                    fi
                                '''
                            }
                        }
                    }
                }
            }
        }
        stage('Quality gate') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    script {
                        def gate = waitForQualityGate(webhookSecretId: 'sonarqube-webhook-secret')
                        if (gate.status != 'OK') {
                            error "SonarQube quality gate failed: ${gate.status}"
                        }
                    }
                }
            }
        }
        stage('Release main') {
            when {
                beforeAgent true
                allOf {
                    branch 'main'
                    not { changeRequest() }
                    not { triggeredBy 'TimerTrigger' }
                }
            }
            agent { label 'arm64' }
            stages {
                stage('Checkout verified commit') {
                    steps {
                        deleteDir()
                        checkout scm
                        sh '''
                            set -eu
                            git checkout --detach "$VERIFIED_COMMIT"
                            test "$(git rev-parse HEAD)" = "$VERIFIED_COMMIT"
                            test -n "$GHCR_PREFIX"
                            echo "Image tag: $IMAGE_TAG"
                        '''
                    }
                }
                stage('Build images') {
                    steps {
                        sh '''
                            set -eu
                            for component in $IMAGE_COMPONENTS; do
                                context="backend/$component"
                                if [ "$component" = frontend ]; then context=frontend; fi
                                docker build \
                                    --label "org.opencontainers.image.source=$SOURCE_URL" \
                                    --label "org.opencontainers.image.revision=$VERIFIED_COMMIT" \
                                    --tag "$GHCR_PREFIX/ecom-$component:$IMAGE_TAG" "$context"
                            done
                        '''
                    }
                }
                stage('Push images') {
                    steps {
                        withCredentials([usernamePassword(credentialsId: 'ghcr-push',
                            usernameVariable: 'GHCR_USER', passwordVariable: 'GHCR_TOKEN')]) {
                            sh '''
                                set +x
                                set -eu
                                export DOCKER_CONFIG="$(mktemp -d)"
                                trap 'rm -rf "$DOCKER_CONFIG"' EXIT
                                trap 'exit 1' HUP INT TERM
                                printf '%s' "$GHCR_TOKEN" | docker login ghcr.io --username "$GHCR_USER" --password-stdin
                                unset GHCR_TOKEN
                                for component in $IMAGE_COMPONENTS; do
                                    image="$GHCR_PREFIX/ecom-$component:$IMAGE_TAG"
                                    docker push "$image"
                                done
                            '''
                        }
                    }
                }
                stage('Deploy to Oracle') {
                    options { timeout(time: 25, unit: 'MINUTES') }
                    steps {
                        withCredentials([
                            sshUserPrivateKey(credentialsId: 'oracle-deploy-key', keyFileVariable: 'DEPLOY_KEY', usernameVariable: 'DEPLOY_SSH_USER'),
                            file(credentialsId: 'oracle-known-hosts', variable: 'DEPLOY_KNOWN_HOSTS')
                        ]) {
                            script {
                                def status = sh(returnStatus: true, script: '''
                                    set +x
                                    set -eu
                                    incoming="$DEPLOY_DIR/.deploy/incoming"
                                    git archive "$VERIFIED_COMMIT" docker-compose.yml deploy/deploy.sh | \
                                        ssh -i "$DEPLOY_KEY" -p "$DEPLOY_PORT" \
                                            -o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
                                            -o UserKnownHostsFile="$DEPLOY_KNOWN_HOSTS" -o ConnectTimeout=10 \
                                            "$DEPLOY_SSH_USER@$DEPLOY_HOST" \
                                            "set -eu; umask 077; mkdir -p '$incoming'; trap 'rm -rf $incoming' EXIT; tar -xf - -C '$incoming'; bash '$incoming/deploy/deploy.sh' '$IMAGE_TAG' '$DEPLOY_DIR' '$incoming/docker-compose.yml'"
                                ''')
                                def outcomes = [
                                    0: "Deployed ${env.IMAGE_TAG} to https://${env.DEPLOY_TARGET}.",
                                    20: 'Image pull failed. The running release was untouched.',
                                    21: 'Deployment failed. Rollback passed local and public health checks.',
                                    22: 'Deployment failed. Rollback restored local health, but public HTTPS still fails.',
                                    23: 'Deployment failed and rollback could not restore local health.'
                                ]
                                env.DEPLOYMENT_RESULT = outcomes[status] ?: "Deployment failed (exit ${status}). Check the console for recovery details."
                                if (status != 0) {
                                    error env.DEPLOYMENT_RESULT
                                }
                                echo env.DEPLOYMENT_RESULT
                            }
                        }
                    }
                    post {
                        aborted { echo 'Deployment interrupted. Check production health before retrying.' }
                    }
                }
            }
        }
    }

    post {
        always {
            script {
                def result = currentBuild.currentResult
                if (result in ['SUCCESS', 'FAILURE', 'UNSTABLE']) {
                    def recipient = env.JENKINS_EMAIL_ADDRESS?.trim()
                    if (!recipient) {
                        echo 'Build email skipped. Set JENKINS_EMAIL_ADDRESS on the controller.'
                        return
                    }
                    catchError(buildResult: 'SUCCESS', stageResult: 'SUCCESS', catchInterruptions: false,
                        message: 'Could not send the Jenkins build email') {
                        emailext(
                            to: recipient,
                            subject: "[Jenkins] ${result} ${env.JOB_NAME} #${env.BUILD_NUMBER}",
                            mimeType: 'text/plain',
                            body: """Build: ${env.JOB_NAME} #${env.BUILD_NUMBER}
Result: ${result}
Revision: ${env.VERIFIED_COMMIT ?: 'Unavailable'}
Deployment: ${env.DEPLOYMENT_RESULT ?: 'No deployment result'}
Console: ${env.BUILD_URL}console
"""
                        )
                    }
                }
            }
        }
    }
}
