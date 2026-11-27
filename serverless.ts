import type { AWS } from '@serverless/typescript';

/** Sole AWS deployment path for Lambda + HTTP API (CDK is infra-only). */
type Stage = 'dev' | 'prod';
const stage = (process.env.SLS_STAGE ?? process.env.STAGE ?? 'dev') as Stage;
const region = 'us-east-1';

const isProd = stage === 'prod';

/** Public app config (not secrets) — edit here, not via deploy-time shell env. */
const stagePublic: Record<
  Stage,
  {
    corsOrigins: string[];
    adminEmails: string;
    emailReplyTo: string;
    emailEnabled: boolean;
    authLogEmailCodes: boolean;
    enableSwagger: boolean;
    seedCatalog: boolean;
    authRequireEmailVerification: boolean;
  }
> = {
  dev: {
    corsOrigins: [
      'http://localhost:3000',
      'https://dev.d25g2ul96gjuuh.amplifyapp.com',
    ],
    adminEmails: 'efagenevalentine@gmail.com',
    emailReplyTo: 'efagenevalentine@gmail.com',
    emailEnabled: true,
    authLogEmailCodes: true,
    enableSwagger: true,
    seedCatalog: false,
    authRequireEmailVerification: false,
  },
  prod: {
    corsOrigins: ['https://dev.d25g2ul96gjuuh.amplifyapp.com'],
    adminEmails: 'efagenevalentine@gmail.com',
    emailReplyTo: 'efagenevalentine@gmail.com',
    emailEnabled: true,
    authLogEmailCodes: false,
    enableSwagger: false,
    seedCatalog: false,
    authRequireEmailVerification: false,
  },
};

const pub = stagePublic[stage] ?? stagePublic.dev;

/** CDK writes infra refs to Parameter Store; Serverless resolves at deploy time. */
const ssm = (key: string) => `\${ssm:/geezee/${stage}/${key}}`;
/** SecureString params (decrypt at Serverless deploy → Lambda env). */
const ssmSecure = (key: string) => `\${ssm:/geezee/${stage}/${key}~true}`;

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
        allowedOrigins: pub.corsOrigins,
        allowedHeaders: ['Authorization', 'Content-Type'],
        allowCredentials: true,
      },
    },
    environment: {
      NODE_OPTIONS: '--experimental-require-module',
      STAGE: stage,
      NODE_ENV: isProd ? 'production' : 'development',
      CORS_ORIGINS: pub.corsOrigins.join(','),
      DB_DRIVER: 'aws-data-api',
      DB_CLUSTER_ARN: ssm('db/cluster-arn'),
      DB_SECRET_ARN: ssm('db/secret-arn'),
      DB_NAME: ssm('db/name'),
      /** JWT signing key — value loaded at cold start from Secrets Manager. */
      JWT_SECRET_ARN: `geezee/${stage}/jwt`,
      /** Paystack — CDK publishes to SSM; values resolved into Lambda env at deploy. */
      PAYSTACK_SECRET_KEY: ssmSecure('paystack/secret-key'),
      CHECKOUT_CALLBACK_BASE_URL: pub.corsOrigins[0] ?? 'http://localhost:3000',
      AUTH_REQUIRE_EMAIL_VERIFICATION: pub.authRequireEmailVerification
        ? 'true'
        : 'false',
      AUTH_LOG_EMAIL_CODES: pub.authLogEmailCodes ? 'true' : 'false',
      ENABLE_SWAGGER: pub.enableSwagger ? 'true' : 'false',
      SEED_CATALOG: pub.seedCatalog ? 'true' : 'false',
      MEDIA_BUCKET: ssm('media/bucket-name'),
      MEDIA_CDN_BASE_URL: ssm('media/cdn-base-url'),
      EMAIL_ENABLED: pub.emailEnabled ? 'true' : 'false',
      EMAIL_FROM: ssm('email/from-address'),
      EMAIL_REPLY_TO: pub.emailReplyTo,
      ADMIN_EMAILS: pub.adminEmails,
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
            Resource: ssm('db/cluster-arn'),
          },
          {
            Effect: 'Allow',
            Action: ['secretsmanager:GetSecretValue'],
            Resource: [
              ssm('db/secret-arn'),
              `arn:aws:secretsmanager:${region}:\${aws:accountId}:secret:geezee/${stage}/jwt-*`,
            ],
          },
          {
            Effect: 'Allow',
            Action: ['s3:PutObject', 's3:PutObjectAcl'],
            Resource: [`${ssm('media/bucket-arn')}/*`],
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
    patterns: ['!**', 'dist/**', 'package.json', 'node_modules/**'],
  },
};

export default config;