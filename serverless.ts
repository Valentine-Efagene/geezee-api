import type { AWS } from '@serverless/typescript';

/** Sole AWS deployment path for Lambda + HTTP API (CDK is infra-only). */
const stage = process.env.SLS_STAGE ?? process.env.STAGE ?? 'dev';
const region = 'us-east-1';
/** CloudFormation stack for shared infra (Aurora, secrets). Override if legacy name still in AWS. */
const cdkInfraStack =
  process.env.CDK_INFRA_STACK ?? `GeezeeDb-${stage}`;
const cdkEmailStack = process.env.CDK_EMAIL_STACK ?? 'GeezeeEmail-dev';

const defaultCors = [
  'http://localhost:3000',
  'https://dev.d25g2ul96gjuuh.amplifyapp.com',
];
const corsOrigins = (process.env.CORS_ORIGINS ?? defaultCors.join(','))
  .split(',')
  .map((origin) => origin.trim())
  .filter(Boolean);

const isProd = stage === 'prod';

const cf = (output: string) => `\${cf:${cdkInfraStack}.${output}}`;
const cfEmail = (output: string) => `\${cf:${cdkEmailStack}.${output}}`;

const config: AWS = {
  service: 'geezee-api',
  frameworkVersion: '4',
  configValidationMode: 'error',
  provider: {
    name: 'aws',
    runtime: 'nodejs20.x',
    region,
    stage,
    memorySize: 512,
    timeout: 29,
    httpApi: {
      cors: {
        allowedOrigins: corsOrigins,
        allowedHeaders: ['Authorization', 'Content-Type'],
        allowCredentials: true,
      },
    },
    environment: {
      // Nest 12 is ESM; some deps (e.g. @nestjs/throttler) still CJS-require Nest packages.
      NODE_OPTIONS: '--experimental-require-module',
      STAGE: stage,
      NODE_ENV: isProd ? 'production' : 'development',
      CORS_ORIGINS: corsOrigins.join(','),
      DB_DRIVER: 'aws-data-api',
      DB_CLUSTER_ARN: cf('ClusterArn'),
      DB_SECRET_ARN: cf('SecretArn'),
      DB_NAME: cf('DatabaseName'),
      // Secrets Manager name (created by CDK); GetSecretValue accepts name or ARN.
      JWT_SECRET_ARN: `geezee/${stage}/jwt`,
      AUTH_LOG_EMAIL_CODES: isProd ? 'false' : 'true',
      ENABLE_SWAGGER: isProd ? 'false' : 'true',
      SEED_CATALOG: 'false',
      MEDIA_BUCKET: cf('MediaBucketName'),
      MEDIA_CDN_BASE_URL: cf('MediaCdnBaseUrl'),
      EMAIL_ENABLED: process.env.EMAIL_ENABLED ?? 'true',
      EMAIL_FROM: process.env.EMAIL_FROM ?? cfEmail('SuggestedFromAddress'),
      EMAIL_REPLY_TO:
        process.env.EMAIL_REPLY_TO ?? 'efagenevalentine@gmail.com',
    },
    iam: {
      role: {
        statements: [
          {
            Effect: 'Allow',
            Action: [
              'rds-data:ExecuteStatement',
              'rds-data:BatchExecuteStatement',
              'rds-data:BeginTransaction',
              'rds-data:CommitTransaction',
              'rds-data:RollbackTransaction',
            ],
            Resource: cf('ClusterArn'),
          },
          {
            Effect: 'Allow',
            Action: ['secretsmanager:GetSecretValue'],
            Resource: [
              cf('SecretArn'),
              // JWT secret (CDK); ARN pattern works before JwtSecretArn output exists.
              `arn:aws:secretsmanager:${region}:\${aws:accountId}:secret:geezee/${stage}/jwt-*`,
            ],
          },
          {
            Effect: 'Allow',
            Action: ['s3:PutObject', 's3:PutObjectAcl'],
            Resource: [`${cf('MediaBucketArn')}/*`],
          },
          {
            Effect: 'Allow',
            Action: ['ses:SendEmail', 'ses:SendRawEmail'],
            Resource: '*',
          },
        ],
      },
    },
  },
  functions: {
    api: {
      name: `geezee-api-${stage}`,
      handler: 'dist/lambda.handler',
      events: [{ httpApi: '*' }],
    },
  },
  package: {
    individually: false,
    patterns: [
      '!**',
      'dist/**',
      'package.json',
      'node_modules/**',
    ],
  },
};

export default config;