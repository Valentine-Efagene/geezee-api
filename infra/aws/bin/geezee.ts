#!/usr/bin/env node
import * as cdk from 'aws-cdk-lib';
import { GeezeeApiLambdaStack } from '../lib/api-lambda-stack';
import { GeezeeDatabaseStack } from '../lib/database-stack';

/** Geezee production region (locked). */
const GEEZEE_AWS_REGION = 'us-east-1';

const app = new cdk.App();

const env = {
  account: process.env.CDK_DEFAULT_ACCOUNT,
  region: GEEZEE_AWS_REGION,
};

const stage = app.node.tryGetContext('stage') ?? 'dev';
const corsOrigin =
  app.node.tryGetContext('corsOrigin') ?? 'http://localhost:3000';
const maxAcu = Number(app.node.tryGetContext('maxAcu') ?? 2);
const migrateAllowCidr = app.node.tryGetContext('migrateAllowCidr') as
  | string
  | undefined;

const database = new GeezeeDatabaseStack(app, `GeezeeDb-${stage}`, {
  env,
  stage,
  maxAcu,
  migrateAllowCidr,
});

const api = new GeezeeApiLambdaStack(app, `GeezeeApi-${stage}`, {
  env,
  stage,
  corsOrigin,
  database,
});
api.addDependency(database);

app.synth();