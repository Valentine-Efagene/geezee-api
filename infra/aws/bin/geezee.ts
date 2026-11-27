#!/usr/bin/env node
import * as cdk from 'aws-cdk-lib';
import { GeezeeDatabaseStack } from '../lib/database-stack';
import { GeezeeEmailStack } from '../lib/email-stack';

/** Geezee production region (locked). */
const GEEZEE_AWS_REGION = 'us-east-1';

const app = new cdk.App();

const env = {
  account: process.env.CDK_DEFAULT_ACCOUNT,
  region: GEEZEE_AWS_REGION,
};

const stage = String(app.node.tryGetContext('stage') ?? 'dev');
if (stage !== 'dev' && stage !== 'prod') {
  throw new Error(`Invalid CDK stage "${stage}" — use dev or prod (-c stage=dev)`);
}
const maxAcu = Number(app.node.tryGetContext('maxAcu') ?? 2);
const migrateAllowCidr = app.node.tryGetContext('migrateAllowCidr') as
  | string
  | undefined;

/** CloudFormation name; `GeezeeDb-{stage}` is legacy in AWS until stack is recreated as `Geezee-{stage}`. */
const infraStackId =
  (app.node.tryGetContext('infraStackId') as string | undefined) ??
  `GeezeeDb-${stage}`;

new GeezeeDatabaseStack(app, infraStackId, {
  env,
  stage,
  maxAcu,
  migrateAllowCidr,
});

/** SES + DNS — one stack per account (dev); shared by Geezee API stages. */
const deployEmailStack =
  app.node.tryGetContext('deployEmailStack') !== 'false';
const emailApexDomain =
  (app.node.tryGetContext('emailApexDomain') as string | undefined) ??
  'valentyne.net';

if (deployEmailStack) {
  new GeezeeEmailStack(app, 'GeezeeEmail-dev', {
    env,
    stage,
    apexDomain: emailApexDomain,
    mailSubdomain:
      (app.node.tryGetContext('emailMailSubdomain') as string | undefined) ??
      'mail',
    fromLocalPart:
      (app.node.tryGetContext('emailFromLocal') as string | undefined) ??
      'noreply',
    dmarcReportEmail: app.node.tryGetContext('emailDmarcReport') as
      | string
      | undefined,
  });
}

app.synth();