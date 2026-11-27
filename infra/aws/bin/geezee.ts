#!/usr/bin/env node
import * as cdk from 'aws-cdk-lib';
import { GeezeeStack } from '../lib/geezee-stack';
import { GeezeeEmailStack } from '../lib/email-stack';
import { resolveOperatorCidr } from '../lib/resolve-operator-cidr';
import { loadEnvSecretsFile, paystackKeysFromEnv } from '../lib/load-env-secrets';

/** Geezee production region (locked). */
const GEEZEE_AWS_REGION = 'us-east-1';

loadEnvSecretsFile();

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
const migrateAllowCidr = resolveOperatorCidr(
  stage,
  app.node.tryGetContext('migrateAllowCidr'),
);

const infraStackId =
  (app.node.tryGetContext('infraStackId') as string | undefined) ??
  `Geezee-${stage}`;

const paystack = paystackKeysFromEnv();

new GeezeeStack(app, infraStackId, {
  env,
  stage,
  maxAcu,
  migrateAllowCidr,
  paystackSecretKey:
    (app.node.tryGetContext('paystackSecretKey') as string | undefined) ??
    paystack.secretKey,
  paystackPublicKey:
    (app.node.tryGetContext('paystackPublicKey') as string | undefined) ??
    paystack.publicKey,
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