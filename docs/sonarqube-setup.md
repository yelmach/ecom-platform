# SonarQube analysis and Jenkins quality gate

This setup analyzes all five Java services and the Angular frontend as one
SonarQube project, `ecom-platform`. Jenkins builds/tests the application, submits
one analysis, and waits for its quality gate before reporting success.

```text
Branch: Checkout → Build and test → Branch analysis → Quality gate
PR: Checkout merged result → Build/test → Sonar analysis → Quality gate
```

The Oracle VM uses native ARM64 images. Compose selects SonarQube Community
Build `26.11.0.134175-community` plus branch plugin `26.11.0`, and PostgreSQL
`17.11-bookworm`. The local Dockerfile checks the plugin/UI release checksums.
Docker pulls the matching host architecture. Base references do not pin image
digests; a publisher can update the content behind a tag.

Run all commands from the repository root on the machine hosting Jenkins and
SonarQube. Complete the [Jenkins setup](jenkins-setup.md) first. Use your own
domains in place of `jenkins.yelmach.com` and `sonar.yelmach.com` when deploying
another installation. Local installations can use the localhost URLs below.

## 1. Files and responsibilities

| File                                                                       | Purpose                                                                                 |
| -------------------------------------------------------------------------- | --------------------------------------------------------------------------------------- |
| [SonarQube Compose](../infra/sonarqube/docker-compose.yml)                 | Runs SonarQube/PostgreSQL, persists their data and connects SonarQube to Jenkins.       |
| [SonarQube Dockerfile](../infra/sonarqube/Dockerfile)                      | Installs matching branch plugin and modified UI into the official base.                 |
| [Analysis properties](../sonar-project.properties)                         | Defines the project, source/test scopes, Java version, bytecode and coverage locations. |
| [Multibranch pipeline](../Jenkinsfile)                                     | Defines branch and merged-PR verification, analysis and quality gates.                  |
| [Agent Dockerfile](../infra/jenkins/agent/Dockerfile)                      | Installs SonarScanner CLI `8.1.0.6389` using the existing Java runtime.                 |
| [Jenkins plugins](../infra/jenkins/controller/plugins.txt)                 | Includes SonarQube Scanner plugin `2.19.0`.                                             |
| [Jenkins configuration](../infra/jenkins/controller/jenkins.yaml)          | Registers the internal SonarQube URL and the analysis credential ID.                    |
| [CI job definition](../infra/jenkins/controller/jobs/ecom-platfrom.groovy) | Creates `ecom-platfrom` using GitHub App discovery.                                     |
| [Makefile](../Makefile)                                                    | Provides SonarQube operations and `make sonar-scan`.                                    |

Server configuration lives in Compose; analysis configuration lives in Git.
The project, tokens and webhook are created once through the UI. Jenkins keeps
credentials in its persistent home, referenced by fixed IDs in configuration.

The custom image installs both components required by the community branch
plugin: its JAR in `/opt/sonarqube/extensions/plugins/` and its matching web UI
in `/opt/sonarqube/web/`. The original web contents are cleared before copying
the replacement. `SONAR_WEB_JAVAADDITIONALOPTS` and
`SONAR_CE_JAVAADDITIONALOPTS` load the same JAR as the `web` and `ce` Java agents.
Do not override these variables without retaining their agent arguments.

Keep the SonarQube and plugin major/minor versions matched. Both downloads use
checksums from the pinned plugin release. Update versions and checksums together
when maintaining the Dockerfile. The extension is maintained by the community,
not SonarSource; follow its [version-specific installation instructions](https://github.com/mc1arke/sonarqube-community-branch-plugin/blob/26.11.0/README.md).

Compose persists PostgreSQL, search data, and logs. Plugins are managed through
the image, so do not mount an existing extensions volume over the packaged JAR.
An existing volume can hide the image's plugin files.

## 2. Prepare the VM

Use the same VM checkout and root `.env` as the application and Jenkins. The
branches discovered for CI must contain `Jenkinsfile`.
The GitHub App determines which repository branches can be discovered.

Elasticsearch requires these host settings:

```bash
sysctl vm.max_map_count fs.file-max
```

The minimum values are `524288` and `131072` respectively. The following stores
persistent values while preserving any higher current values:

```bash
sonar_map_count=$(sysctl -n vm.max_map_count)
sonar_file_max=$(sysctl -n fs.file-max)
printf 'vm.max_map_count=%s\nfs.file-max=%s\n' \
  "$((sonar_map_count < 524288 ? 524288 : sonar_map_count))" \
  "$((sonar_file_max < 131072 ? 131072 : sonar_file_max))" \
  | sudo tee /etc/sysctl.d/99-sonarqube.conf
sudo sysctl -p /etc/sysctl.d/99-sonarqube.conf
```

Compose sets SonarQube's `nofile` limit to `131072` and `nproc` to `8192`.
These satisfy Elasticsearch prerequisites; they are not CPU or RAM caps.
SonarQube uses its image's default JVM settings. Keep sufficient free memory
and disk space while running builds alongside the application; SonarQube's
small-installation guidance starts at 4 GB RAM and 30 GB disk space.

Add these values to the existing `.env`, preserving the other application and
Jenkins settings:

```dotenv
SONARQUBE_PORT=6310
SONAR_DB_NAME=sonar_db
SONAR_DB_USER=sonarqube
SONAR_DB_PASSWORD='REPLACE_WITH_A_STRONG_PASSWORD'
```

Keep `.env` private (`chmod 600 .env`). Do not put analysis or webhook tokens in
this file. PostgreSQL uses these credentials to initialize a fresh database;
changing `.env` does not rotate an existing PostgreSQL user's password.

## 3. Start Jenkins, then SonarQube

For a fresh installation, run the commands below. To preserve data from an
existing installation, follow [Upgrade an existing instance](#upgrade-an-existing-instance).
For an intentional clean reset, follow [Reset an existing instance](#9-reset-an-existing-instance).

```bash
make jenkins-up
make sonarqube-config
make sonarqube-build
make sonarqube-up
make sonarqube-ps
curl -fsS http://127.0.0.1:6310/api/system/status
curl -fsS http://127.0.0.1:6310/api/server/version
```

Jenkins creates `jenkins_jenkins_network`. The SonarQube stack treats that network
as external, so it must exist first. The SonarQube container joins this network
and its own database network; PostgreSQL joins only the database network and
publishes no host port. The build agent uses the host Docker socket for the image stages described in
the [GHCR publishing ](ghcr-deployment.md).

The build downloads the base images and verifies the plugin/UI checksums.
The first startup initializes the database and search indexes. `sonarqube-up`
waits up to seven minutes for healthy services. Expect both services healthy,
system status `"status":"UP"`, and server version `26.11.0.134175`. If the port
differs in `.env`, substitute that port in the curl commands. On failure,
inspect `make sonarqube-logs` for database,
Elasticsearch or host-limit errors; keep Elasticsearch bootstrap checks enabled.

The addresses are:

| Caller                             | Address                                  |
| ---------------------------------- | ---------------------------------------- |
| Browser                            | `https://sonar.yelmach.com`              |
| Host-installed Caddy               | `http://127.0.0.1:6310`                  |
| Jenkins controller and build agent | `http://sonarqube:9000`                  |
| SonarQube webhook callback         | `http://jenkins:8080/sonarqube-webhook/` |

## 4. Configure DNS and Caddy

Create a Cloudflare `A` record for `sonar.yelmach.com` pointing to the VM's public
IP. Add this to the existing `/etc/caddy/Caddyfile`, preserving the application
and Jenkins site blocks:

```caddyfile
sonar.yelmach.com {
    reverse_proxy 127.0.0.1:6310
}
```

```bash
sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
sudo systemctl reload caddy
```

Keep port 6310 bound to localhost. Caddy terminates public HTTPS and uses local
HTTP upstream. With Cloudflare proxying, use Full (strict) after Caddy has its
valid certificate. Add an IPv6 record only if that route works on the VM.

Open `https://sonar.yelmach.com`. Initially log in with `admin` / `admin` and
change the password when prompted. In Administration > Configuration > General
Settings, set the server base URL to `https://sonar.yelmach.com`. This gives users
public links while scanners and callbacks communicate inside Docker.

Accept the third-party plugin notice if displayed. Check the installed plugin
or system information for community branch plugin `26.11.0`; inspect startup
logs if it is missing. A running server alone does not establish that the
extension and both Java agents loaded successfully.

For a local installation, use `http://localhost:6310` without local HTTPS.

## 5. Create the project and Jenkins credentials

1. Create a local SonarQube project with key **ecom-platform** and display name
   **Ecom Platform**. The key must exactly match `sonar.projectKey` in
   [sonar-project.properties](../sonar-project.properties). Keep the built-in
   language profiles and Sonar way quality gate. In the project's new-code
   settings, select **Number of days: 30**.
   Record the actual Sonar way gate conditions shown by this server version.
2. Name the project's main branch **main**. The multibranch pipeline supplies
   `sonar.branch.name` for branch analyses and `sonar.pullrequest.key`,
   `sonar.pullrequest.branch`, `sonar.pullrequest.base` for PR analyses.
   PRs test and analyze the same temporary merged workspace and use its
   generated coverage. Jenkins reports the original PR head SHA to SonarQube
   for GitHub decoration. Before the first PR analysis
   against any target, run that target branch's CI and wait for its Sonar analysis
   to complete. PR builds use this existing baseline instead of reanalyzing the target.
   Branch/PR jobs do not automatically enforce initial baseline ordering; rerun a
   PR whose target analysis was not ready.
3. In **My Account > Security**, generate a **Project Analysis Token** for
   `ecom-platform` using an account with **Execute Analysis** permission on the
   project. Choose an appropriate expiration;
   record the rotation date. SonarQube shows the token when it is generated.
4. In Jenkins, open Manage Jenkins > Credentials > System > Global and create a
   **Secret text** credential with the token and ID **sonarqube-token**.
   If that ID already exists, update its value instead of creating a duplicate.
5. Generate a separate random webhook secret, for example:

   ```bash
   python3 -c 'import secrets; print(secrets.token_hex(32))'
   ```

6. Store that value as another Jenkins **Secret text** credential with ID
   **sonarqube-webhook-secret**.

For a reset installation, generate a new analysis token and update the existing
Jenkins credential. Tokens from the deleted SonarQube database are invalid.
The webhook secret may be reused if its value is available; otherwise replace
it in both Jenkins and SonarQube.

The analysis token authenticates scanner/API requests. The webhook secret
verifies callbacks; it is a different value. Keep both out of Git, console
output and command-line arguments. Rotate the Jenkins analysis credential when
its SonarQube token expires or is revoked.

The single multibranch job uses the `github-app-ecom` credential for GitHub
discovery and checkout. Set up the App installation and repository access using
the [Jenkins ](jenkins-setup.md).

## 6. Configure the project webhook

As the SonarQube system administrator, open **Administration > Configuration >
General settings > Security** and disable **Enable local webhooks validation**
(`sonar.validateWebhooks`), if this version exposes the setting and rejects the private Docker
address below. This setting permits internal destinations for all instance
webhooks, so keep project administration restricted to trusted users. The
callback remains HMAC-signed and is delivered inside the Docker network. See
the [official destination-validation documentation](https://docs.sonarsource.com/sonarqube-community-build/project-administration/webhooks#validating-destinations).

In SonarQube, open the project's Administration > Webhooks and create a webhook:

| Setting | Value                                                     |
| ------- | --------------------------------------------------------- |
| Name    | `jenkins`                                                 |
| URL     | `http://jenkins:8080/sonarqube-webhook/`                  |
| Secret  | The value stored as `sonarqube-webhook-secret` in Jenkins |

Keep the trailing slash. Jenkins' SonarQube plugin provides this callback path.
The callback stays on the Docker network and does not pass through Cloudflare.
The pipeline checks its signature using the referenced Jenkins credential.

## 7. Verify CI after activation

At this point, confirm SonarQube is reachable, the project key is
`ecom-platform`, and the analysis and webhook credentials are saved. On a fresh
installation, proceed to [GHCR and SSH setup](ghcr-deployment.md) before scanning
the multibranch project or enabling the GitHub webhook. Return to the checklist
below when the first main build starts.

### Confirm the first main analysis

1. In Jenkins, open **ecom-platfrom → main → Console Output** for the latest
   build. If the child job is missing, scan the multibranch project and inspect
   its scan log. If there is no build yet, use **Build Now** when ready for a
   release. A successful main build publishes and deploys automatically.
2. Once **Build and test** passes, find the dashboard or task link printed in
   **SonarQube analysis**. In SonarQube, open **Ecom Platform** and select
   **main**. Use **Project Settings → Background Tasks** to check report
   processing if the dashboard is still empty.
3. Confirm the main analysis is visible before testing a PR targeting main.
   A red quality gate can still come from a completed analysis. Jenkins uses
   the gate result separately to decide whether the release can proceed.

If the scanner reports that it is unauthorized or the project does not exist,
check the exact project key first. If the key matches, check that
`sonarqube-token` holds a valid analysis token scoped to that project and that
its owner still has **Execute Analysis** permission. Repeat the build after
correcting the key or updating the credential. A missing `report-task.txt`
after this upload error is a consequence of the rejected report.

### What the pipeline runs

The CI pipeline:

1. Allocates the `arm64` agent, clears its job workspace, and checks out the
   branch or merged PR revision. Maven/npm/scanner caches are outside that workspace.
2. Runs `make verify`. Failing builds/tests stop progress; available JUnit
   reports are published even when verification fails.
3. Invokes `sonar-scanner` inside `withSonarQubeEnv('sonarqube')`, using the
   static analysis properties plus build-specific branch/PR parameters and
   `JAVA_HOME`. The token is passed through the environment. One submission
   includes Java, TypeScript, HTML and CSS. A PR submits the merged-result workspace
   and its generated coverage without another checkout or verification pass.
   Target baseline analysis comes from the target's own branch CI.
4. Releases the agent executor and waits up to ten minutes for the quality
   gate. A rejected branch/PR gate or any analysis error/timeout fails CI.
   The overall timeout is 60 minutes.

The merged-workspace PR scan differs from
[SonarSource's source-checkout prerequisites](https://docs.sonarsource.com/sonarqube-server/analyzing-source-code/setting-up-the-pull-request-analysis.md).
Validate PR new-code attribution, coverage, gates and decoration against the
installed community plugin. If GitHub rejects decoration with `422 No commit
found for SHA`, check that the PR job reported the original PR head SHA
instead of Jenkins' local merge SHA.

Java coverage comes from the four tested services' JaCoCo XML files; frontend
coverage comes from `frontend/coverage/frontend/lcov.info`. Discovery source and
bytecode are analyzed even though discovery currently has no tests/report.
The properties file lists compiled test classes and Surefire report directories
for the four tested services. Tests are classified separately from production
source. Generated outputs,
coverage files and dependencies are not indexed as application source.

In SonarQube, verify that backend and frontend files appear, both coverage formats
were imported and the reported revision matches the branch commit or the PR
head on GitHub. Inspect
webhook delivery status as well as the Jenkins console. Check scanner logs for
missing coverage reports and unresolved Java types. If dependency resolution
warnings appear, configure Java library paths based on those diagnostics.
A rejected quality gate
can reveal real application issues; fix those separately rather than weakening
the gate to make integration look successful.

### Show the quality gate on GitHub pull requests

Use a separate GitHub App for SonarQube. Give it repository **Checks** and
**Pull requests** read/write access plus **Contents** read access. Keep its
webhook inactive and install it only on the project repository. Add the App ID
and private key in SonarQube under **Administration → Configuration →
DevOps Platform Integrations → GitHub**.

In the existing SonarQube project, open **Project Settings → DevOps Platform
Integration**, select the GitHub configuration and bind it to
`yelmach/ecom-platform`. Enable the GitHub summary in **Conversation** if you
want a comment. Run the Jenkins PR job and check both **Checks** and
**Conversation** on GitHub. GitHub's required Jenkins PR status enforces the
build and gate, while the SonarQube feedback shows the analysis details.

## 8. Verify persistence and failure handling

Run these checks after the first real analysis:

- Restart SonarQube/PostgreSQL using the Compose command below, wait for healthy
  services, and confirm the project and analysis history remain available.
- Restart the Jenkins controller, confirm the agent reconnects, and run a child
  job under `ecom-platfrom` again. Jenkins credentials and jobs should persist.
- On Oracle, confirm `uname -m` reports `aarch64` and the scanner runs natively.

```bash
docker compose --env-file .env -f infra/sonarqube/docker-compose.yml restart
make sonarqube-up
```

Use a separate disposable project/job to test deliberate failures, keeping the
real project's history and webhook intact:

- An invalid/revoked analysis token must fail the analysis stage.
- Assign a deliberately rejecting quality gate to the test project: the Jenkins
  gate stage must fail on the reported non-OK status.
- For the missing-webhook timeout check, use an isolated callback endpoint or
  temporarily block callback delivery and ensure processing is still pending
  when `waitForQualityGate` starts. The step first checks completed task status,
  so a fast analysis can finish successfully without waiting for a callback.
- A test/build failure must prevent scanning. Confirm the successful build
  produces all configured coverage reports before running analysis; the scanner
  can warn about missing reports and continue without importing their coverage.

## Operations and backups

| Command                 | Action                                                                           |
| ----------------------- | -------------------------------------------------------------------------------- |
| `make sonarqube-config` | Validate Compose without printing resolved credentials.                          |
| `make sonarqube-build`  | Build the pinned branch-enabled image before stopping an existing server.        |
| `make sonarqube-up`     | Start PostgreSQL/SonarQube and wait for readiness.                               |
| `make sonarqube-ps`     | Show service state.                                                              |
| `make sonarqube-logs`   | Follow both services' logs.                                                      |
| `make sonarqube-down`   | Remove SonarQube containers/private network, preserving volumes.                 |
| `make sonar-scan`       | Scan an already verified checkout; requires scanner and environment credentials. |

Stop SonarQube **before** `make jenkins-down` so its external network connection
is released. Restart Jenkins first. `down` preserves volumes; do not use `-v`
for the real installation. SonarQube's project configuration and history are in
PostgreSQL. Search data and logs have their own named volumes; the extension is baked into the image.

To scan manually from a development machine, install the same CLI on `PATH`
and Java 21 with `JAVA_HOME` set. Run `make verify` first, then run
`make sonar-scan` with `SONAR_HOST_URL` and `SONAR_TOKEN` supplied through the
process environment. This target uses the static paths in
`sonar-project.properties`; it does not build the application or read `.env`.
For manual branch analysis, add the explicit `sonar.branch.name` parameter to
the scanner invocation so the selected checkout is attributed to the correct
branch. Only successful main branch builds continue to publishing and deployment.

## Upgrade an existing instance

SonarQube Community Build supports a direct update from 26.6 to 26.11.
Upgrade the base image, branch plugin JAR, and plugin web UI together.
Keep PostgreSQL and the named data volumes for this upgrade. See
[SonarQube's upgrade path](https://docs.sonarsource.com/sonarqube-community-build/server-update-and-maintenance/update/determine-path).

1. Build the new image while the old service is still running.

   ```bash
   make sonarqube-config
   make sonarqube-build
   ```

2. Record the old image version and back up PostgreSQL outside the checkout.
   Test migration using a restore of that backup on a separate instance with
   its own database and volumes. Keep that instance off the production Jenkins
   network and prevent it from sending notifications to GitHub or Jenkins.
   Repeat the backup during the live maintenance window once running analyses
   have finished and SonarQube is stopped. Keep PostgreSQL running for the dump.

   ```bash
   (
     set -eu
     umask 077
     mkdir -p "$HOME/sonarqube-backups"
     backup="$HOME/sonarqube-backups/sonarqube-$(date +%Y%m%d-%H%M%S).dump"
     docker compose --env-file .env -f infra/sonarqube/docker-compose.yml \
       exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$backup"
     docker compose --env-file .env -f infra/sonarqube/docker-compose.yml \
       exec -T postgres pg_restore --list < "$backup" > /dev/null
     printf 'Saved database backup to %s\n' "$backup"
   )
   ```

3. In the live maintenance window, let Jenkins builds that use SonarQube finish
   and avoid starting another one. Stop just SonarQube before the final backup.
   After the dump succeeds, bring up the new server without waiting for the
   health check, since database migration may require a browser confirmation.

   ```bash
   docker compose --env-file .env -f infra/sonarqube/docker-compose.yml stop sonarqube
   # Repeat the backup commands in step 2 here before starting the new server.
   docker compose --env-file .env -f infra/sonarqube/docker-compose.yml \
     up -d --no-deps --no-build --force-recreate --renew-anon-volumes sonarqube
   ```

   The base image declares an anonymous volume at `/opt/sonarqube/extensions`.
   Renewing anonymous volumes lets Docker populate it with the new image's
   plugin JAR. The named PostgreSQL, search, and log volumes are preserved.
   If a local override mounts a named volume or bind mount over
   `/opt/sonarqube/extensions`, remove that mapping from the override before
   recreating the service.

4. Open `https://sonar.yelmach.com/setup` and complete the database upgrade if
   prompted. Wait for the server status to become `UP`, then confirm the
   version, project history, and branch plugin. In your account's **Appearance**
   settings, choose **Dark**. Run an existing Jenkins PR job and confirm the
   gate returns to Jenkins and SonarQube posts its check and summary in GitHub.
   [SonarQube Docker update steps](https://docs.sonarsource.com/sonarqube-community-build/server-update-and-maintenance/update/update)

To revert after a database migration, restore the pre-upgrade backup into a clean
database for the old SonarQube image. Use fresh search data for that restored
instance so the indexes rebuild from the restored database.

## 9. Reset an existing instance

Use this procedure only when intentionally starting with an empty SonarQube
installation, such as installing an older server version for a compatible plugin.
It deletes SonarQube projects, users, settings, tokens, analysis history, search
indexes, and logs. Jenkins data and application data belong to separate Compose
projects and are not targeted by these commands.

First ensure no Jenkins build is using SonarQube. Validate and build the desired
image before stopping the running server:

```bash
make sonarqube-config
make sonarqube-build
```

After a successful build, remove only this stack's containers and data volumes:

```bash
docker compose --env-file .env -f infra/sonarqube/docker-compose.yml down --volumes
```

An extensions volume from an installation that declared one may remain because
the Compose file does not declare it. With the default `sonarqube` project name,
remove that unused volume if present:

```bash
if docker volume inspect sonarqube_sonarqube_extensions >/dev/null 2>&1; then
  docker volume rm sonarqube_sonarqube_extensions
fi
```

Stop if either removal fails. Do not run these commands against the application
Compose file or use a system-wide volume prune. Then start the empty instance:

```bash
make sonarqube-up
make sonarqube-ps
curl -fsS http://127.0.0.1:6310/api/system/status
curl -fsS http://127.0.0.1:6310/api/server/version
```

Repeat sections 4–6 to initialize the administrator account, recreate the project,
select Sonar way and the 30-day new-code definition, replace the Jenkins analysis
token, and recreate the signed webhook. Complete the analysis and persistence
checks before relying on the quality gate. Normal shutdown uses
`make sonarqube-down`, which preserves data.

## Verify the installation

Run branch and PR child jobs under `ecom-platfrom` and confirm:

- The agent and scanner run natively on ARM64.
- Build and test stages succeed and Jenkins publishes JUnit results.
- Analysis includes all five Java services and the Angular frontend, with
  production and test files classified correctly.
- JaCoCo and LCOV reports are imported, and scanner logs contain no unexplained
  missing-report or unresolved-type warnings.
- The signed webhook reaches Jenkins and the quality-gate stage completes.
- Project history and Jenkins credentials survive service restarts.

Follow the isolated failure checks in step 8 to verify token rejection, gate
rejection and callback timeout. Public DNS/TLS and administrator login also need
to be checked on the VM. A local configuration check does not verify a complete
analysis or its quality gate.

References: [Linux prerequisites](https://docs.sonarsource.com/sonarqube-community-build/server-installation/pre-installation/linux),
[SonarScanner CLI](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/scanners/sonarscanner),
[Java analysis](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/languages/java),
[Jenkins quality gate](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/ci-integration/jenkins-integration/pipeline-pause).
