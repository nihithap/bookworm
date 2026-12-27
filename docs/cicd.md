# CI/CD

Workflows: [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) (build, test, scan, publish, promote) and [`.github/workflows/deploy.yml`](../.github/workflows/deploy.yml) (one deployment of one image to one environment; called by `ci.yml` and run by hand for rollbacks).
AWS side: [`docs/aws-architecture.md`](aws-architecture.md).

## 1. Branch flow

| Branch | What runs | Ends in |
|---|---|---|
| `feature/*` | Build → Unit test ∥ Integration test → Sonar ∥ Docker build | Nothing is published |
| Pull request to `develop` or `main` | The same | Required checks for merging |
| `develop` | The same, then Push to ECR → Deploy **dev** | Dev runs the commit |
| `main` | The same, then Push to ECR → Deploy **staging** → (approval) → Deploy **prod** | The same image runs in staging, then prod |

```mermaid
flowchart LR
    b[Build] --> u[Unit test]
    b --> i[Integration test]
    u --> s[Sonar<br/>quality gate]
    i --> s
    u --> d[Docker build<br/>image.tar]
    i --> d
    s --> p[Push to ECR<br/>scan, stop on CRITICAL]
    d --> p
    p --> dev[Deploy dev<br/>develop only]
    p --> stg[Deploy staging<br/>main only]
    stg --> prod[Deploy prod<br/>main only, reviewer approves]
```

Stage details:

- **Build**: `mvn -DskipTests package` over all 17 modules. Fails fast on a compile error before the slow stages start.
- **Unit test**: `mvn verify -pl '!bookworm-app'`. Mockito and `@WebMvcTest` tests in every module; no database.
- **Integration test**: `bookworm-app` against PostgreSQL 16 in a Testcontainers container (the runner has Docker): Flyway migrations, repositories, the full REST API, security, the order workflow.
- **Sonar**: restores the JaCoCo data from both test jobs, builds the aggregate coverage report, runs the scanner and **waits for the quality gate**. A failed gate stops the pipeline before an image is published. It does not run for pull requests from forks, which get no secrets.
- **Docker build**: builds the image from the repository's `Dockerfile` with BuildKit cache, saves it as an artifact. The image tested here is the one pushed.
- **Push to ECR**: loads that artifact, pushes it tagged with the full commit SHA, waits for the ECR scan and **fails on any CRITICAL finding**. The tag is immutable. A re-run of the same commit sees the tag exists and does not push again.
- **Deploy**: `deploy.yml` checks the tag exists, records the tag running now, updates the `bookworm-<env>-apprunner` stack with `ImageTag=<sha>` (through the CloudFormation execution role), then calls `/actuator/health/readiness` on the service URL for up to 3 minutes.

`develop` and `main` runs never cancel each other. Feature branch and pull request runs cancel the older run of the same ref. Two deployments to the same environment never run at once; the second waits.

## 2. Environment configuration

Create three GitHub **environments** (Settings → Environments): `dev`, `staging`, `prod`.

| Setting | dev | staging | prod |
|---|---|---|---|
| Deployment branches | `develop` | `main` | `main` |
| Required reviewers | none | none | at least one person who did not write the change |
| Wait timer | none | none | optional, for example 10 minutes |

Variables (not secret; Settings → Environments → each environment → Variables):

| Variable | Scope | Value |
|---|---|---|
| `AWS_REGION` | each environment | for example `ap-south-1` |
| `AWS_ROLE_ARN` | each environment | Output `GitHubActionsRoleArn` of `bookworm-<env>-iam` |
| `CFN_EXECUTION_ROLE_ARN` | each environment | Output `CloudFormationExecutionRoleArn` of `bookworm-<env>-iam` |
| `ECR_REPOSITORY` | repository | `bookworm/app` |
| `SONAR_HOST_URL` | repository | `https://sonarcloud.io` or your SonarQube URL |
| `SONAR_PROJECT_KEY` | repository | project key in Sonar |
| `SONAR_ORGANIZATION` | repository | SonarCloud organisation; leave empty for SonarQube |

Per-environment application and infrastructure settings live in [`deploy/environments/<env>.env`](../deploy/environments), in the repository, reviewed like code. `deploy-stack.sh` passes each stack only the keys it declares. Before first use, edit `GitHubOrg` and `GitHubRepo` in all three files, and `AlarmEmail`.

Branch protection on `main` and `develop`: require pull requests, require the checks `Build`, `Unit test`, `Integration test`, `Sonar` and `Docker build`, and block force pushes.

## 3. Secrets required

| Name | Where | Why |
|---|---|---|
| `SONAR_TOKEN` | Repository secret | The only GitHub secret. A token of a Sonar user who may analyse this project. |

That is deliberate. There are **no AWS access keys** in GitHub: AWS access is by OIDC role (`id-token: write`), and the role's trust policy accepts only this repository and only the matching GitHub environment. The application's own secrets (JWT key, payment gateway, carrier webhook, download link, database password) are created and held by AWS Secrets Manager and are read by the running service, never by the pipeline.

Secrets that a person must still set outside the pipeline:

- `bookworm/<env>/payment-gateway-secret` is a generated placeholder. Overwrite it with the gateway's real shared secret before taking live payments (`aws secretsmanager put-secret-value`), then redeploy.
- `bookworm/<env>/carrier-webhook-secret` must be given to the carrier so webhooks verify.

## 4. Rollback strategy

Every release is an immutable image tag (the commit SHA), and the tag a service runs is one CloudFormation parameter. Rolling back is deploying an older tag. Four layers, from automatic to manual:

| # | Failure | What happens | Who acts |
|---|---|---|---|
| 1 | The new instances do not become healthy (crash, bad config, Flyway fails) | App Runner keeps the old version serving, marks the deployment failed, and CloudFormation rolls the stack back to the previous `ImageTag`. The job fails. | Nobody; fix forward |
| 2 | The deployment succeeded but the smoke test fails | The workflow's last step redeploys the previous tag (read from the stack before the update) and the job stays red | Nobody; investigate |
| 3 | The release is healthy but wrong (found later) | Run workflow **Deploy to App Runner** by hand: choose the environment and the **previous tag** from ECR (`aws ecr describe-images --repository-name bookworm/app --query 'sort_by(imageDetails,&imagePushedAt)[-5:].imageTags'`). Prod waits for its reviewer as usual. Takes about as long as a deployment (3 to 6 minutes). | On-call engineer |
| 4 | The stack is stuck in `UPDATE_ROLLBACK_FAILED` | `aws cloudformation continue-update-rollback --stack-name bookworm-<env>-apprunner` (the pipeline role may do this), then redeploy | On-call engineer |

Staging gives the first warning: prod deploys only after staging passed its smoke test, and the same image is promoted (nothing is rebuilt).

**The database is the part that does not roll back.** Flyway only moves forward and the new version has already migrated the schema when it starts. So:

1. Write migrations **backwards-compatible with the previous release** (expand and contract): add nullable columns and new tables in release N; stop reading old columns in release N+1; drop them in release N+2. A rollback of the code then always meets a schema it understands.
2. Never edit a migration that has been applied; add a new `V<n>`.
3. If a migration itself damages data, restore from RDS point-in-time recovery into a new instance (14 days in prod), then repoint the `apprunner` stack; or restore the final snapshot. Practise this in staging before it is needed.
4. Prod runs at least 2 instances, and App Runner replaces them one at a time, so for a short while old and new code share the database. This is why step 1 matters.

After a **database password rotation** (RDS rotates it every 7 days) the running instances still hold the old password, because App Runner reads secrets only at start. Existing connections keep working but a new connection after a pool refresh fails. Start a redeploy after each rotation: `aws apprunner start-deployment --service-arn <arn>`. See risk R2 in the [review](architecture-review.md).

## 5. First-time setup checklist

1. Deploy the infrastructure stacks in the order given in [`aws-architecture.md`](aws-architecture.md#deployment-order-first-time-in-an-account).
2. Create the three GitHub environments and the variables above, with the role ARNs from the `iam` stack outputs.
3. Add `SONAR_TOKEN`. Create the Sonar project.
4. Protect `main` and `develop`.
5. Merge to `develop`. The first run creates the dev App Runner stack; then deploy the `cloudwatch` stack for dev.
6. Prove the rollback: in dev, run **Deploy to App Runner** with a previous tag and confirm the service URL answers.
