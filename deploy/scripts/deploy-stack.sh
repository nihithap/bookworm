#!/usr/bin/env bash
# Deploy one CloudFormation stack of one environment.
#
#   deploy/scripts/deploy-stack.sh <stack> <environment> [Key=Value ...]
#
#   stack        network | ecr | secrets | rds | iam | waf | apprunner | cloudwatch
#   environment  dev | staging | prod   (reads deploy/environments/<environment>.env)
#   Key=Value    extra parameter overrides; they win over the environment file (the pipeline passes ImageTag)
#
# Optional environment variables:
#   CFN_ROLE_ARN  CloudFormation execution role to pass with --role-arn (the pipeline sets it)
#   DRY_RUN=true  create the change set and print it, do not execute it
set -euo pipefail

if [ "$#" -lt 2 ]; then
  sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'
  exit 64
fi

stack="$1"
environment="$2"
shift 2

root="$(cd "$(dirname "$0")/../.." && pwd)"
env_file="${root}/deploy/environments/${environment}.env"
[ -f "${env_file}" ] || { echo "No such environment file: ${env_file}" >&2; exit 66; }

case "${stack}" in
  network)    template="01-network.yaml" ;;
  ecr)        template="02-ecr.yaml" ;;
  secrets)    template="03-secrets.yaml" ;;
  rds)        template="04-rds.yaml" ;;
  iam)        template="05-iam.yaml" ;;
  waf)        template="06-waf.yaml" ;;
  apprunner)  template="07-apprunner.yaml" ;;
  cloudwatch) template="08-cloudwatch.yaml" ;;
  *) echo "Unknown stack: ${stack}" >&2; exit 64 ;;
esac
template_file="${root}/deploy/cloudformation/${template}"

# Values from the environment file, then the overrides given on the command line.
declare -A values=()
while IFS= read -r line || [ -n "${line}" ]; do
  case "${line}" in ''|'#'*) continue ;; esac
  values["${line%%=*}"]="${line#*=}"
done < "${env_file}"
for pair in "$@"; do
  values["${pair%%=*}"]="${pair#*=}"
done

project="${values[ProjectName]:?ProjectName is missing from ${env_file}}"
if [ "${stack}" = "ecr" ]; then
  stack_name="${project}-ecr"            # one repository per account and region
else
  stack_name="${project}-${environment}-${stack}"
fi

# Keep only the parameters this template declares, so one file can serve every stack.
declared="$(aws cloudformation get-template-summary --template-body "file://${template_file}" \
  --query 'Parameters[].ParameterKey' --output text)"
overrides=()
for name in ${declared}; do
  if [ -n "${values[${name}]+set}" ]; then
    overrides+=("${name}=${values[${name}]}")
  fi
done

args=(
  cloudformation deploy
  --template-file "${template_file}"
  --stack-name "${stack_name}"
  --capabilities CAPABILITY_NAMED_IAM
  --no-fail-on-empty-changeset
  --tags "Project=${project}" "Environment=${environment}" "ManagedBy=cloudformation"
)
[ "${#overrides[@]}" -gt 0 ] && args+=(--parameter-overrides "${overrides[@]}")
[ -n "${CFN_ROLE_ARN:-}" ] && args+=(--role-arn "${CFN_ROLE_ARN}")
[ "${DRY_RUN:-false}" = "true" ] && args+=(--no-execute-changeset)

echo "Deploying ${stack_name} from ${template}"
aws "${args[@]}"
