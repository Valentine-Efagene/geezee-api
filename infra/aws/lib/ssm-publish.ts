import * as ssm from 'aws-cdk-lib/aws-ssm';
import { Construct } from 'constructs';

/** AWS Systems Manager Parameter Store (Standard String), not Secrets Manager. */
export function publishGezeeSsmString(
  scope: Construct,
  id: string,
  stage: string,
  key: string,
  value: string,
  description?: string,
): void {
  new ssm.StringParameter(scope, id, {
    parameterName: `/geezee/${stage}/${key}`,
    stringValue: value,
    description,
    tier: ssm.ParameterTier.STANDARD,
  });
}

/** SecureString for third-party API keys (Paystack, etc.). */
export function publishGezeeSsmSecureString(
  scope: Construct,
  id: string,
  stage: string,
  key: string,
  value: string,
  description?: string,
): void {
  new ssm.StringParameter(scope, id, {
    parameterName: `/geezee/${stage}/${key}`,
    stringValue: value,
    description,
    type: ssm.ParameterType.SECURE_STRING,
  });
}