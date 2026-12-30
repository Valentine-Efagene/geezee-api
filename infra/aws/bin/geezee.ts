#!/usr/bin/env node
import * as cdk from 'aws-cdk-lib';
import { GeezeeApiDomainStack } from '../lib/api-domain-stack';
import { GeezeeStack } from '../lib/geezee-stack';
import { GeezeeEmailStack } from '../lib/email-stack';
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

const infraStackId =
  (app.node.tryGetContext('infraStackId') as string | undefined) ??
  `Geezee-${stage}`;

const paystack = paystackKeysFromEnv();

const mediaCorsOrigins =
  (app.node.tryGetContext('mediaCorsOrigins') as string[] | undefined) ??
  (stage === 'prod'
    ? ['https://geezeehairs.com', 'https://www.geezeehairs.com']
    : [
        'http://localhost:3000',
        'https://dev.d25g2ul96gjuuh.amplifyapp.com',
      ]);

new GeezeeStack(app, infraStackId, {
  env,
  stage,
  mediaCorsOrigins,
  paystackSecretKey:
    (app.node.tryGetContext('paystackSecretKey') as string | undefined) ??
    paystack.secretKey,
  paystackWebhookSigningSecret:
    (app.node.tryGetContext('paystackWebhookSigningSecret') as string | undefined) ??
    paystack.webhookSigningSecret,
});

/** SES + DNS — one stack per account (dev); shared by Geezee API stages. */
const deployEmailStack =
  app.node.tryGetContext('deployEmailStack') !== 'false';
const emailApexDomain =
  (app.node.tryGetContext('emailApexDomain') as string | undefined) ??
  'geezeehairs.com';

const httpApiId = app.node.tryGetContext('httpApiId') as string | undefined;
const apiApexDomain =
  (app.node.tryGetContext('apiApexDomain') as string | undefined) ??
  emailApexDomain;

if (httpApiId?.trim()) {
  new GeezeeApiDomainStack(app, `GeezeeApiDomain-${stage}`, {
    env,
    stage,
    apexDomain: apiApexDomain,
    apiSubdomain:
      (app.node.tryGetContext('apiSubdomain') as string | undefined) ?? 'api',
    httpApiId: httpApiId.trim(),
  });
}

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