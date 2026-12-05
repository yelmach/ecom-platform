# set up Jenkins and a build agent on Oracle Cloud

This documents the Jenkins setup used by this project: a Dockerized
controller and a separate build agent on the Oracle Ampere A1 VM, with Ubuntu
24, 4 OCPUs and 24 GB RAM. Caddy runs directly on Ubuntu and provides HTTPS for
`jenkins.yelmach.com`.

Follow the steps below to reproduce the installation and inspect the build
environment with `make jenkins-agent-check`. This command checks the agent directly;
there is no separate diagnostic Jenkins job. Follow the [SonarQube ](sonarqube-setup.md)
to configure code analysis and the CI quality gate.

For a fresh VM, start with the [manual deployment ](manual-deployment.md)
to install host tools and establish a working application release. This guide
ends with Jenkins and its agent ready. Complete
[SonarQube setup](sonarqube-setup.md) and
[automated deployment setup](ghcr-deployment.md#6-rebuild-jenkins-and-start-the-pipeline)
before activating branch discovery and automatic builds.

## 1. Understand the controller and agent

The **controller** manages users, configuration, jobs and scheduling. The
**agent** executes build commands and contains the project's development tools.
The controller has zero build executors; the agent has one, so it runs one build
at a time.

```mermaid
flowchart LR
    Browser[Browser] -->|HTTPS:443| Caddy[Caddy on Ubuntu]
    Caddy -->|HTTP to localhost:6300| Controller[Jenkins controller:8080]
    Agent[Build agent] -->|WebSocket over Docker network| Controller
```

The agent connects to `http://jenkins:8080/` using Docker's service DNS. Users
open `https://jenkins.yelmach.com/`. These addresses serve different purposes:
internal agent communication and public browser access.

Only the controller's web port is published, bound to `127.0.0.1:6300` on the VM.
No public agent port or port 50000 is needed for this WebSocket connection.
The Jenkins Compose project, network and volumes are separate from the running
application.

## 2. Prepare the repository and tools

The VM needs Docker Engine, the Docker Compose plugin, Git and Make. Caddy and
the domain are already part of the VM setup. Check the tools:

```bash
docker version
docker compose version
git --version
make --version
uname -m
```

On the Oracle VM, expect `aarch64`. The agent image is built natively there;
its `arm64` Jenkins label selects the node but does not emulate a CPU.

Use the existing project checkout on the VM. Pull the committed Jenkins files
from the branch containing them, then run the remaining commands from the
repository root. There is no need to clone the project again if it is already
there. For a fresh VM checkout, for example:

```bash
git clone --branch main https://github.com/yelmach/ecom-platform.git
cd ecom-platform
```

Use the branch containing the reviewed infrastructure files if you maintain
them separately. The VM checkout branch is independent of the `main` release job.

## 3. Understand the Jenkins files

All Jenkins infrastructure lives under `infra/jenkins/`:

| File                                                                                                                  | What it does                                                                                                                                                               |
| --------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [docker-compose.yml](../infra/jenkins/docker-compose.yml)                                                             | Runs the controller and agent, sets environment variables, networking, health check and persistent volumes.                                                                |
| [controller/Dockerfile](../infra/jenkins/controller/Dockerfile)                                                       | Builds the controller from Jenkins `2.580.1-jdk21`, installs plugins and includes the configuration files.                                                                 |
| [controller/plugins.txt](../infra/jenkins/controller/plugins.txt)                                                     | Lists the required plugins with explicit versions. Dependencies are resolved by the plugin installer.                                                                      |
| [controller/jenkins.yaml](../infra/jenkins/controller/jenkins.yaml)                                                   | Declares the administrator, permissions, public URL, executors and agent using Jenkins Configuration as Code (JCasC).                                                      |
| [controller/init.groovy.d/ghcr-credentials.groovy](../infra/jenkins/controller/init.groovy.d/ghcr-credentials.groovy) | Creates or updates the GHCR credential at startup without replacing other credentials.                                                                                     |
| [controller/.dockerignore](../infra/jenkins/controller/.dockerignore)                                                 | Limits the controller build context to configuration, job and startup files.                                                                                               |
| [agent/Dockerfile](../infra/jenkins/agent/Dockerfile)                                                                 | Extends the inbound-agent image with Node 24/npm, Git, Make, Chromium, Python, native build tools, SonarScanner CLI and the SSH client. Java 21 comes from the base image. |
| [agent/.dockerignore](../infra/jenkins/agent/.dockerignore)                                                           | Limits the agent build context to its Dockerfile.                                                                                                                          |
| [Multibranch pipeline](../Jenkinsfile)                                                                                | Verifies branches and merged PRs, submits branch/PR Sonar analysis, and enforces gates.                                                                                    |
| [Multibranch job](../infra/jenkins/controller/jobs/ecom-platfrom.groovy)                                              | Discovers GitHub branches and origin PRs through the App credential.                                                                                                       |

The root [Makefile](../Makefile) wraps Compose commands. The root
[.env.example](../.env.example) lists the Jenkins settings to add to the ignored
`.env` file. Jenkins reads these Docker settings from `.env`; `.env.local`
remains for manually running the application during development.

### Why configuration is stored in code

The controller Dockerfile installs plugins using `jenkins-plugin-cli`. The
plugins have the following roles:

| Plugin                  | Purpose                                                                                  |
| ----------------------- | ---------------------------------------------------------------------------------------- |
| `configuration-as-code` | Loads controller settings from YAML.                                                     |
| `workflow-aggregator`   | Provides Pipeline support for Jenkinsfiles.                                              |
| `git`                   | Checks out Git repositories.                                                             |
| `github-branch-source`  | Discovers branches/origin PRs, authenticates with the GitHub App, and reports CI status. |
| `credentials-binding`   | Makes stored credentials available to pipeline steps.                                    |
| `junit`                 | Publishes test reports.                                                                  |
| `job-dsl`               | Creates jobs from Groovy definitions.                                                    |
| `matrix-auth`           | Assigns permissions explicitly.                                                          |
| `sonar`                 | Connects analysis and quality-gate callbacks to Jenkins.                                 |

Compose sets `CASC_JENKINS_CONFIG` to
`/usr/share/jenkins/config/jenkins.yaml`. On startup, JCasC configures:

- A local administrator account using values supplied through the environment.
- Disabled account signup and administrator permissions for the configured user.
  Anonymous users receive no granted permissions.
- Zero controller executors and the public Jenkins URL.
- One permanent inbound node named `jenkins-agent`, with one executor, workspace
  `/home/jenkins/agent`, label `arm64`, and exclusive usage for matching jobs.
- The `ecom-platfrom` CI job and SonarQube installation.

The Job DSL file defines **where to fetch the pipeline**. The Jenkinsfile defines
**what that pipeline does**. Both are needed to recreate the job automatically.

The YAML and Job DSL files are baked into the controller image under
`/usr/share/jenkins/config/`. They are kept outside `/usr/share/jenkins/ref/jobs/`
so Docker's reference-file copying does not put Groovy source into Jenkins'
persisted job directory. Plugin files use the image's normal reference directory.

The setup wizard is disabled through `JAVA_OPTS` because account creation and
permissions are already configured in code. There is no initial unlock-password
step. Compose sets no explicit CPU or RAM caps, and there is no explicit Java
heap limit. The JVM selects its heap size automatically. One agent executor
limits concurrent builds, not the resources an individual build can consume.

## 4. Set the root .env values

Add the Jenkins settings to the VM's existing `.env`, preserving its application
settings. For a fresh checkout with no `.env`, copy `.env.example` first and
configure its application values as needed.

```dotenv
JENKINS_PORT=6300
JENKINS_PUBLIC_URL=https://jenkins.yelmach.com/
JENKINS_ADMIN_ID=admin
JENKINS_ADMIN_PASSWORD='REPLACE_WITH_A_STRONG_PASSWORD'
JENKINS_REPOSITORY_URL=https://github.com/yelmach/ecom-platform.git
JENKINS_AGENT_SECRET=
GHCR_PREFIX=ghcr.io/yelmach
GHCR_USERNAME=yelmach
GHCR_TOKEN=
```

Make automatically supplies the host socket group ID to Compose so the agent
can use Docker. A startup script creates or updates `ghcr-push` from `GHCR_USERNAME` and
`GHCR_TOKEN` when both are supplied, preserving other credentials. Empty values
leave any existing credential untouched. For initial controller setup, leave
the token blank until configuring publishing in the
[GHCR deployment ](ghcr-deployment.md).

Use a real strong password and the branch containing the Jenkins files. Single
quotes prevent Compose from interpreting `$` inside a password; use a password
without a single quote when using this example's quoting. Keep credentials out
of the repository URL. Leave the agent secret blank only for the first setup;
Jenkins generates it after the controller creates the node. Preserve an existing
working secret when updating an installation.

```bash
chmod 600 .env
make jenkins-config
```

Compose uses `.env` for substitution and explicitly passes only the selected
Jenkins settings into the controller. A variable existing in `.env` alone does
not make it available inside a container.

`jenkins-config` checks Compose configuration quietly. Set the controller
settings in `.env` before startup. The agent secret may be empty during initial
controller setup; set it before starting the agent. JCasC and Job DSL are
validated when Jenkins starts.
Full Compose config output includes credentials, so keep that output private.

## 5. Build and start the controller

```bash
make jenkins-up
make jenkins-ps
```

This builds the controller image and starts only the controller. The first build
downloads plugins; unchanged builds reuse Docker cache. The command waits up to
five minutes for the login endpoint to become healthy.

During startup, Jenkins reads the YAML, creates the administrator and agent
node, and creates the verification job. The agent node is initially offline
because its container has not connected yet. To inspect startup:

```bash
make jenkins-logs
```

Look for completed initialization and inspect any plugin, JCasC or Job DSL errors
if startup fails. Press Ctrl+C to stop following logs; this does not stop Jenkins.

## 6. Connect the domain through Caddy

Create a Cloudflare `A` record for `jenkins.yelmach.com` pointing to the VM's
public IP. Add an `AAAA` record only if the VM is reachable over IPv6.

Add this block to the existing `/etc/caddy/Caddyfile`, preserving other sites:

```caddyfile
jenkins.yelmach.com {
    reverse_proxy 127.0.0.1:6300
}
```

Validate and reload:

```bash
sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
sudo systemctl reload caddy
```

Caddy handles public HTTPS and forwards requests over local HTTP. Keep port
6300 private; browser traffic reaches Caddy through ports 80/443. If Cloudflare
proxying is enabled, use Full (strict) once Caddy has a valid origin certificate.

Open `https://jenkins.yelmach.com/` and log in with `JENKINS_ADMIN_ID` and
`JENKINS_ADMIN_PASSWORD`. No setup wizard is required. In a private/incognito
window, viewing jobs should require login.

For a local installation, set `JENKINS_PUBLIC_URL=http://localhost:6300/` and
browse that address. Local HTTPS and a self-signed certificate are not required.

## 7. Retrieve the agent secret and connect it

In Jenkins, open **Manage Jenkins > Nodes > jenkins-agent**. This node was
created automatically; do not create a second node manually. Its settings are:

| Setting     | Value                                      |
| ----------- | ------------------------------------------ |
| Name        | `jenkins-agent`                            |
| Executors   | `1`                                        |
| Remote root | `/home/jenkins/agent`                      |
| Label       | `arm64`                                    |
| Usage       | Only jobs with a matching label expression |
| Launcher    | Inbound agent                              |

Copy the inbound connection secret shown on the node page into the VM's `.env`
as `JENKINS_AGENT_SECRET`. This authenticates the agent to Jenkins; it is not an
administrator password or a GitHub token.

```bash
make jenkins-agent-up
make jenkins-agent-check
```

The agent image builds, then its container connects using the node name, secret,
internal controller URL and WebSocket option from Compose. It runs as the
`jenkins` user rather than root. Check that the node is **online** in Jenkins.

The tool check should print `aarch64` on Oracle, Java 21, Node 24/npm, Git, Make
Chromium, Docker, SonarScanner and SSH. It also checks write access to the workspace and caches. If the
node remains offline, inspect:

```bash
make jenkins-agent-logs
```

A running container does not prove the agent has authenticated. A missing or
incorrect secret prevents connection. Start the controller first during initial
setup: a plain Compose `up` starts both services, including an unconfigured agent.

## 8. Verify Git access

The multibranch job uses `JENKINS_REPOSITORY_URL` to identify the GitHub owner
and repository. Its source credential is `github-app-ecom`, used for authenticated
discovery, checkout, and commit-status reporting. Each eligible branch must
contain the root `Jenkinsfile` and the build/test foundation it invokes.

### GitHub App credentials

The controller's plugin list includes GitHub Branch Source, which supplies the
**GitHub App** credential type. Rebuild/recreate the controller with
`make jenkins-up` after updating the plugin list; its named home volume preserves
jobs and credentials. Wait for active builds to finish before restarting it.

1. Open GitHub personal **Settings → Developer settings → GitHub Apps → New
   GitHub App**. Use a unique name such as `ecom-platform-jenkins-yelmach` and
   the repository URL as the homepage.
2. Set the webhook URL to `https://jenkins.yelmach.com/github-webhook/`.
   Keep webhook delivery inactive until the Jenkins receiver and multibranch
   job are configured. No user authorization callback is needed for this
   repository integration; leave OAuth user authorization disabled.
3. Set repository permissions: **Contents: Read-only**, **Metadata: Read-only**,
   **Pull requests: Read-only**, and **Commit statuses: Read and write**.
   No organization or account permissions are required.
4. Subscribe to **Push**, **Pull request**, **Create**, **Delete**, and
   **Repository** events where available. These cover commits, PR lifecycle,
   and repository/branch discovery events.
5. Limit installation to your own account. Create the App, record its **App ID**,
   and generate/download a private key. Install it using **Only select
   repositories**, selecting `yelmach/ecom-platform`.
6. Convert the downloaded key to PKCS#8 on your own machine, substituting the
   actual downloaded filename:

   ```bash
   umask 077
   openssl pkcs8 -topk8 -inform PEM -outform PEM \
     -in /path/to/downloaded-key.pem -out /tmp/ecom-jenkins-app-pkcs8.pem -nocrypt
   ```

7. In Jenkins, open **Manage Jenkins → Credentials → System → Global
   credentials → Add Credentials**. Choose **GitHub App**, use ID
   `github-app-ecom`, enter the App ID, and paste the converted private key.
   Use GitHub.com's default API endpoint. Restrict inferred repository access
   to the current repository where that advanced option is available.
8. Save the credential. Keep the key outside Git and do not share it in logs
   or chat. The App ID is not the installation ID or OAuth client ID.

The App credential enables authenticated discovery and status reporting once
referenced by a multibranch job. It does not convert a standalone job, configure
PR checkout, or restrict release stages on its own. Connect webhook delivery
and verify discovery only after the multibranch job and pipeline are configured.

Reference: [GitHub Branch Source App authentication](https://github.com/jenkinsci/github-branch-source-plugin/blob/master/docs/github-app.adoc).

### Signed GitHub webhook delivery

The controller configuration references Secret text credential
`github-webhook-secret` and validates GitHub webhook signatures using SHA-256.
This secret is separate from the App private key and from the SonarQube webhook
secret. Configure it before enabling webhook delivery:

1. Generate a random secret on your own machine:

   ```bash
   python3 -c 'import secrets; print(secrets.token_hex(32))'
   ```

2. In Jenkins **Manage Jenkins → Credentials → System → Global credentials**,
   create a **Secret text** credential containing that value, with ID
   `github-webhook-secret`. Update the existing credential if the ID exists.
3. In GitHub **Settings → Developer settings → GitHub Apps**, open the App's
   general settings. Set its webhook URL to
   `https://jenkins.yelmach.com/github-webhook/` and paste the same value into
   **Webhook secret**. Save while keeping delivery inactive until the
   multibranch job and its pipeline are ready.
4. The `githubpluginconfig` block loads the credential reference at startup.
   The secret itself stays in Jenkins Credentials. In **Manage Jenkins → System → GitHub**, verify the shared-secret
   configuration references `github-webhook-secret` with SHA-256. Do not add
   a separate manually managed configuration that conflicts with JCasC.

Keep webhook delivery inactive until the
[activation steps](ghcr-deployment.md#6-rebuild-jenkins-and-start-the-pipeline).
During activation, confirm both webhook delivery and the resulting child build.

### Multibranch CI

The Job DSL creates **ecom-platfrom** with GitHub App credential
`github-app-ecom`. One GitHub source discovers all repository branches, including
main and branches with open PRs, using branch discovery strategy `3`. It also
discovers open same-repository PRs using PR discovery strategy `1`, which checks
out each PR merged with its current target. A push to a branch with an open PR
runs both its branch job and its PR job. Fork PRs and tags are not discovered.
Standard GitHub Branch Source webhook handling triggers branch-push and PR builds.
No custom full-repository indexing is requested on each push. A target-only change
is not a required PR rebuild trigger; a later PR build uses the then-current target.
Manual repository scans may also detect changed PR merge revisions.

The script path is **Jenkinsfile**. Every branch to
be built must contain that file, including PR source branches and target branches.
Distribute the reviewed root Jenkinsfile through normal PRs before creating or
scanning this job. Existing branches with an older root Jenkinsfile are also
discoverable and could execute that older workflow, including release stages.
Update every retained branch that will be discovered, or remove obsolete
branches, before enabling discovery. A newly created branch from an updated
target inherits the CI file automatically.

Before activating the job, ensure main and other intended targets contain the
build/test foundation used by CI: `make verify`, the referenced service projects,
and `sonar-project.properties` with matching report paths. Bootstrap these through
a reviewed PR if a target still has older build tooling. Before the first PR
analysis, analyze its target through its branch job. Run `make verify` from the
bootstrap source checkout before adoption.

For an existing installation, wait for active builds and approval prompts to
finish or cancel them. In Jenkins, delete **ecom-ci**, **agent-check**, and
**ecom-multibranch** if present. This intentionally discards those jobs' histories.
Removing their source definitions does not delete jobs already stored in Jenkins.
Keep the Jenkins home volume: it contains the App, webhook, and Sonar credentials.

If the existing controller has the custom push-indexing startup script, remove
its persisted copy before running `make jenkins-up`. Run from the repository root
after active builds finish:

```bash
DOCKER_GID="$(stat -c '%g' /var/run/docker.sock)" \
  docker compose --env-file .env -f infra/jenkins/docker-compose.yml exec jenkins \
  rm -f /var/jenkins_home/init.groovy.d/multibranch-push-indexing.groovy \
        /var/jenkins_home/init.groovy.d/multibranch-push-indexing.groovy.override
```

Recreate the controller during activation to unload an already registered
subscriber. The persisted copy in Jenkins home needs the cleanup above.

Do not recreate the removed jobs. The single configured job is **ecom-platfrom**.
Its root Jenkinsfile runs publishing and deployment only for the main branch
job after CI passes. PR jobs targeting main do not enter those stages.

The controller and agent started in steps 5 and 7 are enough for this phase.
The project can exist before any branch children appear. Initial indexing can
start a main build and deploy if CI passes. Activate indexing after setting up
SonarQube, registry access, and SSH deployment.
Continue to the [SonarQube ](sonarqube-setup.md), then follow the
[deployment 's activation steps](ghcr-deployment.md#6-rebuild-jenkins-and-start-the-pipeline).
Run the validation checklist below after activation.

| Build           | Checks                                                                                        |
| --------------- | --------------------------------------------------------------------------------------------- |
| Ordinary branch | Build/test, branch Sonar analysis, quality gate.                                              |
| Main            | Build/test, branch analysis, gate, image build/push, automatic deployment/rollback.           |
| Origin PR       | Checkout temporary merge; build/test once; Sonar PR analysis on that workspace; quality gate. |

The PR workflow uses one merged-result checkout for verification, coverage and
Sonar PR analysis. It does not switch back to the source or rebuild the target.
Jenkins tests and scans the merged workspace and passes the original PR head
SHA to SonarQube so GitHub can attach the check to a commit it knows.

This merged-workspace analysis differs from SonarSource's documented PR checkout
prerequisites, which require the original source. Verify new-code attribution,
coverage, quality-gate results and GitHub decoration with the installed community
plugin before relying on this flow for merge protection.
See [SonarSource's PR setup requirements](https://docs.sonarsource.com/sonarqube-server/analyzing-source-code/setting-up-the-pull-request-analysis.md).

Before the first PR analysis against a target, run its branch CI and confirm
SonarQube has completed that branch analysis. Branch and PR jobs do not enforce
this ordering automatically; rerun a PR if its target baseline was not ready.
Subsequent target branch builds maintain the baseline. It need not be the exact
target commit used for the merge. The PR's own gate determines its quality result.
Gate waits release the agent.

Each child job keeps its latest 10 builds. Branch/PR jobs cancel their previous
run when superseded. Main builds queue without aborting the preceding build,
so main releases do not overlap and a new push does not cancel an active release.
The overall/stage timeouts, manual aborts and host failures can still interrupt a run.
Closed/deleted child jobs are eligible for removal after
7 days; cleanup runs during subsequent indexing. Require the Jenkins status
`continuous-integration/jenkins/pr-merge` on GitHub's `main` protection rule
after the first successful automatic PR build.

Validate all of the following:

1. A push to any repository branch starts branch CI.
2. Opening/updating a PR starts the merged-result workflow. Subsequent source
   pushes run both branch CI and PR CI.
3. A PR targeting a non-main branch runs the same merged-result checks without deployment.
4. Conflicts, failing tests, rejected gates, and gate timeouts fail CI.
5. A newer feature/PR push cancels the older child-job build; main builds queue.
6. The Sonar UI shows separate branch/PR results with correct revisions.
7. Feature and PR builds never push images or deploy. Successful main builds
   build/push images and deploy automatically, without an approval prompt.
8. Direct pushes to main follow the same release stages as PR merges; failed
   tests or gates prevent release. A newer main push queues behind an active run.

GitHub PR decoration is separate from Jenkins commit statuses and requires
SonarQube's GitHub App integration. A missing Sonar PR comment is not proof that
Jenkins failed to report its CI status.

### Main release stages

The root Jenkinsfile preserves separate **Checkout**, **Build and test**,
**SonarQube analysis**, and **Quality gate** stages. PR builds test and analyze
the same merged-result workspace without an additional source verification stage.
**Release main** requires the main branch job and excludes PR jobs. It contains
separate **Checkout verified commit**, **Build images**, **Push images**, and
**Deploy to Oracle** stages sharing one agent and release checkout.
Main releases use the exact verified commit and the existing deployment script.
Set up GHCR and SSH credentials using the [deployment ](ghcr-deployment.md)
before allowing main builds. No merge-provenance API check or manual deployment
approval is required. Every new main commit, including direct pushes, is eligible.

## 9. Verify the CI workflow

Run `make jenkins-agent-check` to inspect the agent's tools and cache permissions.
This Make target executes a shell check in the agent container; it does not
create a Jenkins job. After activating CI in the deployment , use a
feature branch child job to inspect the console output and JUnit results:

```text
backend/*/target/surefire-reports/TEST-*.xml
frontend/reports/junit/*.xml
```

The first full run downloads dependencies and fills the Maven/npm caches.
Application databases and the application's `.env` are not needed in the build
workspace. The workflow has a 60-minute timeout. Superseded branch/PR builds are
canceled within their child job; main builds queue without aborting the previous
run. A successful tool check alone does not establish that project tests,
analysis, and quality gates have passed.

## 10. Verify restart and persistence

Restart the controller:

```bash
DOCKER_GID="$(stat -c '%g' /var/run/docker.sock)" \
  docker compose --env-file .env -f infra/jenkins/docker-compose.yml restart jenkins
make jenkins-ps
```

Wait for it to become healthy, then log in again. Confirm **ecom-platfrom** and
its child-job history remain available, and the agent reconnects. Run an eligible
branch job again to check scheduling, checkout, tests, and analysis.

The named volumes preserve:

| Volume         | Data                                                                               |
| -------------- | ---------------------------------------------------------------------------------- |
| `jenkins_home` | Controller configuration, users, credentials, agent secret and jobs/build history. |
| `agent_work`   | Agent work directory and build workspaces.                                         |
| `maven_cache`  | Maven downloads under `/home/jenkins/.m2`.                                         |
| `npm_cache`    | npm cache under `/home/jenkins/.npm`.                                              |
| `sonar_cache`  | Scanner engine, runtime and analyzer downloads under `/home/jenkins/.sonar`.       |

Compose prefixes these names with project `jenkins`, for example
`jenkins_jenkins_home`. `make jenkins-down` removes containers and the network
while retaining volumes. Do not use `down -v` for an installation whose data you
want to keep. Back up Jenkins home, including its secrets, and protect the backup.
Replacing Jenkins home changes the generated agent secret.

## Updating the configuration

Change YAML, job definitions and plugins in Git. Then update the VM checkout
and run `make jenkins-up` to rebuild/recreate the controller when needed.
Code-managed settings, including the configured administrator password and job
definition, are reapplied on startup; dashboard edits to those settings may be
overwritten. Rebuild the agent with `make jenkins-agent-up` after changing its
Dockerfile. Deployment settings are described in the
[deployment ](ghcr-deployment.md). An unchanged `make jenkins-up` does not force a restart.

The build agent mounts the host Docker socket for image builds and publishing.
Make detects the socket group ID when starting the agent; see the
[GHCR publishing ](ghcr-deployment.md). Docker access gives trusted
pipeline code control over the host Docker engine. No application data volumes
are mounted directly into the agent. SonarQube connects to its network as
described in the
[SonarQube ](sonarqube-setup.md); stop that stack before removing the Jenkins
network. Successful main builds publish images and deploy through SSH automatically;
configure the two SSH credentials using [automated deployment](ghcr-deployment.md).
Feature and PR jobs stop after their quality gate.

## Configure build email

1. Enable 2-Step Verification on the Gmail account and generate an
   [app password for Jenkins](https://support.google.com/accounts/answer/185833).
2. In **Manage Jenkins → Credentials → System → Global credentials**, add a
   **Username with password** credential with ID `gmail-smtp`. Use
   your Gmail address as the username and the Gmail app password as the
   password. Keep the password in Jenkins Credentials.
3. Set `JENKINS_EMAIL_ADDRESS` to the same Gmail address in the VM's private root
   `.env`, then run `make jenkins-up` from the updated checkout. In **Manage
   Jenkins → System → Extended E-mail Notification**, confirm
   `smtp.gmail.com`, port `587`, TLS and credential `gmail-smtp`.
   Jenkins uses `JENKINS_EMAIL_ADDRESS` for both sender and recipient.
   Leave it blank to skip build emails.
4. Run a feature branch build and check the inbox for its status and console
   link. Verify a failing branch run sends a failure email. Release emails
   include the deployment or rollback outcome when available.

Successful, failed and unstable runs send email. Jenkins skips aborted runs,
including those canceled by a newer push. Check the build console for SMTP
errors. An email error preserves the original build result.

## Verify the monthly scan

The `main` child job runs at **03:00 on the first day of each month** in the
`Africa/Casablanca` timezone. The schedule is installed after a main build runs
the updated Jenkinsfile. On that child job, check **Build Triggers** for
`TZ=Africa/Casablanca` and `0 3 1 * *`. For a timer-triggered build, confirm
the tests and quality gate run and **Release main** is skipped. A manual
**Build Now** on main is eligible for release, so use a timer build to verify
the scan-only path.

## Troubleshooting

| Symptom                                                         | Check                                                                                                                                     |
| --------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| Controller never becomes healthy                                | Inspect `make jenkins-logs` for plugin, JCasC or Job DSL errors.                                                                          |
| Public hostname fails but local port works                      | Check DNS, the Caddy site block and `sudo systemctl status caddy`.                                                                        |
| Agent remains offline                                           | Check its node name, connection secret and `make jenkins-agent-logs`.                                                                     |
| Job waits for an agent                                          | Confirm `jenkins-agent` is online and has label `arm64`.                                                                                  |
| Jenkinsfile cannot be loaded                                    | Check the repository URL, branch, committed script path and private-repository credential.                                                |
| Full verification fails                                         | Inspect the first failing build/test command in the job console and available test reports.                                               |
| SonarQube rejects the analysis upload or the dashboard is empty | Check the scanner output, project key and token using the [first analysis checklist](sonarqube-setup.md#confirm-the-first-main-analysis). |

## Command reference

Run these commands from the repository root after configuring `.env`:

| Command                    | Action                                                       |
| -------------------------- | ------------------------------------------------------------ |
| `make jenkins-config`      | Validate Compose quietly.                                    |
| `make jenkins-up`          | Build/start/wait for the controller only.                    |
| `make jenkins-agent-up`    | Build/start the agent with its configured connection secret. |
| `make jenkins-ps`          | Show container state.                                        |
| `make jenkins-logs`        | Follow controller logs.                                      |
| `make jenkins-agent-logs`  | Follow agent logs.                                           |
| `make jenkins-agent-check` | Check agent tools and cache permissions.                     |
| `make jenkins-down`        | Remove containers/network, retaining volumes.                |

References: [Jenkins Docker image](https://github.com/jenkinsci/docker),
[JCasC](https://plugins.jenkins.io/configuration-as-code/),
[Job DSL integration with JCasC](https://github.com/jenkinsci/job-dsl-plugin/blob/master/docs/JCasC.md).
