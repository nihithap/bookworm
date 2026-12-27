# Architecture review: Bookworm on AWS

Reviewer's view of the whole solution: the Spring Boot backend (modular monolith, 17 Maven modules, 8 domains), the AWS design ([`aws-architecture.md`](aws-architecture.md)), the templates and the pipeline ([`cicd.md`](cicd.md)).

**Verdict: not ready for production traffic yet.** The design is sound and secure by default, but nothing in the AWS path has been run, one platform decision needs an answer first, and two operational gaps (password rotation, database privileges) need closing. None is large. Section 3 lists what to do, in order.

## 0. What was and was not checked

| Checked | How |
|---|---|
| Application: 159 tests pass, whole reactor compiles, module boundaries clean, schema migrates on PostgreSQL 16 | Earlier stages; embedded PostgreSQL, not Testcontainers |
| CloudFormation templates are well-formed and consistent | `cfn-lint` 1.64: 0 errors. Only warnings: App Runner resource types are in maintenance mode |
| Workflows are well-formed | `actionlint` 1.7.12: clean (no ShellCheck on the machine, so `run:` scripts were not shell-linted) |
| `deploy-stack.sh` | Run under Git Bash against a stub `aws`: parameter filtering, values with spaces, overrides and flags are right; `bash -n` clean |
| ADOT agent download | SHA-256 of the real v2.33.0 jar matches the value pinned in the `Dockerfile` |

| **Not checked** | Consequence |
|---|---|
| Any template deployed to AWS | IAM permission gaps, naming or limit errors will only show on first deploy. Expect 1–3 small fixes |
| The workflows run on GitHub | Same. Artifact hand-off between the Sonar jobs, the `-Dsonar.*` paths and the `-pl` commands are reasoned, not run |
| `docker build` and the Testcontainers tests | Docker is not installed on the build machine. `PostgresInitializer` has never started a real container |
| X-Ray traces arriving | The agent and variables follow AWS's documentation; no trace has been seen |
| Load, failover and restore | No numbers exist for throughput, latency or recovery time |

## 1. Scorecard

Scores are 1–5 and reflect evidence, not intent. A design that is sound but unproven is held at 3.

| Dimension | Score | Why |
|---|:-:|---|
| **Security** | **4** | Strong defaults: no AWS keys in CI, OIDC bound to repository and environment, four narrow roles, secrets generated and injected, private encrypted database with TLS forced, WAF, immutable and scanned images. Held back by: the application uses the database owner account, egress to the internet is open on 443 once NAT is on, the JWT key is one shared HMAC secret, nothing has been penetration tested |
| **Scalability** | **3** | The service is stateless and scales by concurrency from 2 to 6 instances; the database can grow storage and class. Held back by: one deployable scales as a whole, JVM instances take about a minute to start so scale-out lags a burst, no cache in front of catalog reads, no connection pooler, no read replica, and `MaxSize` is a spend guard that is not tuned to any measured load |
| **Reliability** | **3** | Multi-AZ database, 2+ instances, health checks on liveness, automatic and manual rollback, backups with 14-day recovery, deletion protection. Held back by: single region, no restore or failover rehearsed, RDS password rotation breaks new connections until a redeploy (R2), and the platform's availability status (R1) |
| **Performance** | **2** | Sensible design (open-in-view off, pooled connections, indexed schema, 2 vCPU in prod) but **no measurement at all**. No load test, no p99 target, search relies on the database alone. The score rises only with data |
| **Cost** | **3.5** | Per-second billing and scale-to-minimum suit uneven traffic; Graviton database; dev has no NAT; sampling caps X-Ray. About $685 a month, 79% in prod, of which the database and NAT are 59%. Held back by NAT being on by default in prod and no budget alarm in the templates |
| **Observability** | **3.5** | Logs with retention, 9 alarms to an encrypted topic, dashboard, X-Ray, Performance Insights, slow-query logs, a metric from application errors. Held back by: plain-text logs (no JSON, no trace id in the log line), no SLOs or burn-rate alarms, traces never seen working, no synthetic probe from outside |
| **Maintainability** | **4** | Module boundaries enforced by a check (0 violations), Flyway migrations, 82.8% line coverage, one environment file per environment, one script to deploy any stack, templates split by lifecycle. Held back by: branch coverage 54.5%, promotion (29%) and recommendation (25%) barely tested, infrastructure changes are manual by design (no pipeline for them) |
| **Overall** | **3.4 / 5** | Good foundations; the gaps are verification and operations, not design |

## 2. Risks

Likelihood (L) and impact (I) are H/M/L. **R1 and R2 should be resolved before the first production deployment.**

| # | Risk | L | I | Mitigation |
|---|---|:-:|:-:|---|
| **R1** | **App Runner is closed to new customers** (AWS documentation). The templates also lint as "maintenance mode since 2026-03-31". In an account that does not already use App Runner, the stack cannot be created; in one that does, the platform may stop getting features | H | H | Confirm the target account can create App Runner services. Decide now whether to accept the platform for its lifetime or move to ECS Express Mode or ECS on Fargate. The move is contained: ECR, RDS, Secrets Manager, IAM, CloudWatch, WAF and the build half of the pipeline stay; only `07-apprunner.yaml`, the instance role's trust and the deploy step change |
| **R2** | **RDS rotates the database password every 7 days; App Runner reads secrets only at start.** After a rotation, running instances keep their old password; any new connection (pool refresh, idle timeout, failover) fails authentication | H | H | Short term: a redeploy after every rotation (`aws apprunner start-deployment`). Proper: an EventBridge rule on the rotation-success event that calls `StartDeployment`; or have the application re-read the secret on authentication failure; or use IAM database authentication (enabled in the template) with short-lived tokens |
| **R3** | **Infrastructure and pipeline have never run.** Permissions in the narrow roles are reasoned from documentation | H | M | Deploy all stacks to a sandbox account first; run the pipeline end to end on a throw-away repository; expect to widen one or two IAM actions. The `cloudformation:*` actions used by `aws cloudformation deploy` are the likeliest gap |
| **R4** | **The Testcontainers suite has never run**, only a local embedded-PostgreSQL copy. If it fails on GitHub the pipeline stops at the integration stage | M | M | Run the workflow on a feature branch before relying on it |
| **R5** | **The application connects as the database owner.** An injection flaw or a leaked connection could drop or alter any table. Flyway needs DDL rights, the running application does not | M | H | Create two database users: a migration user for Flyway (`spring.flyway.user`) and a runtime user with only DML. Needs a migration and a second secret |
| **R6** | **Test coverage is uneven**: branches 54.5%; promotion 29%, recommendation 25%, store 53%, payment 72%; coupons, gift points and returns have no API test. Payment and promotion are where money moves | M | H | Add API tests for coupons, gift points, returns and payment failure paths; make the Sonar quality gate require coverage on new code |
| **R7** | **No performance baseline.** The instance size, `MaxSize`, pool size and alarm thresholds are estimates | H | M | Load test staging with the order workflow at twice the expected peak; set the p99 target; tune `MaxConcurrency` (80 concurrent requests per instance may be too many for the heavier endpoints) |
| **R8** | **One region.** A regional outage is an outage; recovery is a restore from backup into another region by hand | L | H | Accept for launch and write the runbook, or add cross-region snapshot copy (cheap) and a documented rebuild from the templates |
| **R9** | **Flyway runs at application start.** A slow migration exceeds the roughly 100-second health-check window, App Runner replaces the instance mid-migration, and the retry starts again | M | M | Keep migrations short; for large ones, run them as a separate step before deployment and let the application only validate |
| **R10** | **One shared JWT HMAC key.** Rotating it signs every user out; a leak lets anyone mint tokens | L | H | Support two keys at once (key id in the token header) so rotation is gradual; consider asymmetric signing |
| **R11** | **The payment gateway secret is a generated placeholder.** A deployment looks healthy but cannot take real payments | M | M | Overwrite the secret with the gateway's value and test a real sandbox payment before launch |
| **R12** | **Environments share an AWS account and one ECR repository.** A mistake with administrator rights in dev can affect prod | M | M | Prefer one account per environment (an AWS Organization). The templates already take the environment as a parameter, and ECR would then be one repository per account |
| **R13** | **Outbound traffic is open on 443** once NAT is on, so a compromised instance can send data anywhere | L | M | Route egress through a firewall or restrict by destination (AWS Network Firewall, or a proxy with an allow-list) |
| **R14** | **Sampling and logging can hide the one request that matters** (10% of prod traces; REJECT-only flow logs) | M | L | Keep every error trace with tail sampling in the collector later; switch flow logs to ALL if an investigation needs it |
| **R15** | **No cost guard.** `MaxSize` caps App Runner but nothing alerts on a bill | L | M | Add an AWS Budget and a Cost Anomaly Detection monitor on the account |

## 3. Improvements

**Before production (blockers)**

1. Resolve R1 in writing: platform decision and account eligibility.
2. Fix R2 (rotation → redeploy), then rehearse a rotation in staging.
3. Run everything once in a sandbox account (R3, R4): templates, the pipeline, a rollback, a database restore from snapshot.
4. Split database users (R5).
5. Load test staging and set the numbers that are guesses today (R7).
6. Put the real payment gateway secret in and test with the gateway's sandbox (R11).

**First month**

7. Cover coupons, gift points, returns and payment failures with API tests; raise branch coverage; make the Sonar gate enforce it (R6).
8. A custom domain with an ACM certificate and Route 53 (the default `awsapprunner.com` URL is not a product URL). Add HSTS in the application.
9. Structured JSON logs with the trace id in each line, so a log line and an X-Ray trace can be joined. Define two or three SLOs (availability, p99 of checkout and search) and alarm on burn rate.
10. A synthetic check from outside AWS against `/actuator/health/readiness` and a public catalog read.
11. AWS Budget and Cost Anomaly Detection (R15). Enable GuardDuty and Security Hub at the account level.
12. `cfn-guard` or Checkov on the templates in the pipeline, and a pipeline for infrastructure changes with a manual approval, so infra changes stop depending on one person's laptop.
13. JWT key rotation with two active keys (R10).

**Later, when load or risk justifies it**

14. Cache catalog and recommendation reads (Caffeine in-process first; ElastiCache if instances disagree too much).
15. RDS Proxy for connection pooling and fast failover; a read replica for search and reporting.
16. Split a domain into its own service only when its scaling or release rhythm differs. The modules and the ports and events between them already allow it.
17. Cross-region snapshot copy and a tested regional recovery (R8). Reserved capacity for the prod database once its size is stable.
18. Canary or blue/green releases. App Runner does not offer them, which is a point in favour of moving to ECS with CodeDeploy if R1 forces a move anyway.

## 4. Production readiness checklist

`[x]` is in the repository and checked as described in section 0. `[ ]` needs an action or a decision. Unchecked items are not defects in what was delivered; they are what stands between it and production.

**Platform and infrastructure**
- [ ] App Runner is available to the target account, or an alternative is chosen (R1)
- [x] Infrastructure as code for network, registry, database, secrets, IAM, WAF, service, monitoring
- [x] Parameters per environment; secure defaults (private database, encryption, TLS, deletion protection, final snapshot)
- [ ] Every stack deployed once in a non-production account without error (R3)
- [ ] `AlarmEmail`, `GitHubOrg`, `GitHubRepo` set in the three environment files
- [ ] Production in its own AWS account (R12)
- [ ] Custom domain, certificate and DNS

**Security**
- [x] No stored AWS credentials; OIDC bound to repository and environment
- [x] Least-privilege roles for image pull, runtime, stack changes and pipeline
- [x] Secrets generated by Secrets Manager, encrypted with a customer-managed key, injected at start
- [x] Database private, encrypted, TLS forced; container non-root; images scanned and tagged immutably
- [x] WAF with rate limit and managed rules (staging and prod block; dev counts)
- [ ] Database runtime user without DDL rights (R5)
- [ ] Real payment gateway and carrier webhook secrets set (R11)
- [ ] WAF rules run in `Count` on staging first, false positives reviewed, then `Block`
- [ ] Penetration test or an independent security review
- [ ] GuardDuty, Security Hub, CloudTrail confirmed on at account level

**Application**
- [x] 159 tests, 82.8% line coverage, boundaries check clean; schema validated against migrations
- [x] Liveness and readiness probes; graceful shutdown; Problem Details errors
- [ ] Testcontainers integration suite green on GitHub runners (R4)
- [ ] Tests for promotion, recommendation, returns, coupons, gift points, payment failures (R6)
- [ ] Load test and agreed p99 targets; `MaxConcurrency`, pool and instance size tuned (R7)
- [ ] Migrations proven backwards-compatible with the previous release (expand and contract)

**Delivery**
- [x] Build, unit, integration, Sonar gate, Docker build, push with vulnerability stop, deploy with smoke test
- [x] One image promoted dev → staging → prod; prod needs an approver
- [x] Automatic rollback on a failed or unhealthy deployment; manual rollback by tag
- [ ] Pipeline run end to end, including a rollback, on a feature branch and on `develop`
- [ ] Branch protection, the GitHub environments, their variables and `SONAR_TOKEN` created

**Operations**
- [x] Logs with retention, alarms to an encrypted topic, dashboard, traces, slow-query logging
- [ ] Alarm recipients confirmed; each alarm has a runbook line saying what to look at first
- [ ] Rotation of the database password handled (R2) and rehearsed
- [ ] Restore from snapshot and point-in-time rehearsed; recovery time written down
- [ ] On-call owner and escalation path named
- [ ] Budget alarm and cost anomaly monitor (R15)
- [ ] First X-Ray trace seen end to end through the database call
