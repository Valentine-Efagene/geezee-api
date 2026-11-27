import * as cdk from 'aws-cdk-lib';
import * as apigwv2 from 'aws-cdk-lib/aws-apigatewayv2';
import * as apigwv2Integrations from 'aws-cdk-lib/aws-apigatewayv2-integrations';
import * as lambda from 'aws-cdk-lib/aws-lambda';
import { NodejsFunction } from 'aws-cdk-lib/aws-lambda-nodejs';
import * as logs from 'aws-cdk-lib/aws-logs';
import * as secretsmanager from 'aws-cdk-lib/aws-secretsmanager';
import { Construct } from 'constructs';
import * as path from 'node:path';
import type { GeezeeDatabaseStack } from './database-stack';

const API_ROOT = path.resolve(__dirname, '../../..');

export interface GeezeeApiLambdaStackProps extends cdk.StackProps {
  stage: string;
  database: GeezeeDatabaseStack;
  /** Comma-separated origins for CORS */
  corsOrigin?: string;
}

/**
 * NestJS API on Lambda + API Gateway HTTP API (matches PRD).
 * Build API first: `npm run build` in the API repo (output includes lambda.handler).
 */
export class GeezeeApiLambdaStack extends cdk.Stack {
  public readonly httpApi: apigwv2.HttpApi;
  public readonly apiFunction: NodejsFunction;

  constructor(scope: Construct, id: string, props: GeezeeApiLambdaStackProps) {
    super(scope, id, props);

    const { stage, database, corsOrigin = 'http://localhost:3000' } = props;

    const jwtSecret = new secretsmanager.Secret(this, 'JwtSecret', {
      secretName: `geezee/${stage}/jwt`,
      description: `JWT signing secret (${stage})`,
      generateSecretString: {
        secretStringTemplate: '{}',
        generateStringKey: 'secret',
        excludePunctuation: true,
        passwordLength: 48,
      },
    });

    this.apiFunction = new NodejsFunction(this, 'ApiFunction', {
      functionName: `geezee-api-${stage}`,
      entry: path.join(API_ROOT, 'src/lambda.ts'),
      handler: 'handler',
      runtime: lambda.Runtime.NODEJS_20_X,
      projectRoot: API_ROOT,
      depsLockFilePath: path.join(API_ROOT, 'package-lock.json'),
      bundling: {
        minify: true,
        sourceMap: true,
        target: 'node20',
        externalModules: ['@nestjs/microservices', '@nestjs/websockets'],
      },
      memorySize: 512,
      timeout: cdk.Duration.seconds(29),
      environment: {
        STAGE: stage,
        CORS_ORIGINS: corsOrigin,
        NODE_ENV: stage === 'prod' ? 'production' : 'development',
        DB_DRIVER: 'aws-data-api',
        DB_CLUSTER_ARN: database.clusterArn,
        DB_SECRET_ARN: database.secretArn,
        DB_NAME: database.databaseName,
        JWT_SECRET: jwtSecret.secretValueFromJson('secret').toString(),
        AUTH_LOG_EMAIL_CODES: stage === 'prod' ? 'false' : 'true',
        SEED_CATALOG: 'false',
      },
      logRetention:
        stage === 'prod'
          ? logs.RetentionDays.ONE_MONTH
          : logs.RetentionDays.ONE_WEEK,
    });

    database.cluster.grantDataApiAccess(this.apiFunction);
    database.cluster.secret?.grantRead(this.apiFunction);
    jwtSecret.grantRead(this.apiFunction);

    this.httpApi = new apigwv2.HttpApi(this, 'HttpApi', {
      apiName: `geezee-api-${stage}`,
      corsPreflight: {
        allowHeaders: ['Authorization', 'Content-Type'],
        allowMethods: [apigwv2.CorsHttpMethod.ANY],
        allowOrigins: corsOrigin.split(',').map((s) => s.trim()),
        allowCredentials: true,
      },
    });

    const integration = new apigwv2Integrations.HttpLambdaIntegration(
      'ApiIntegration',
      this.apiFunction,
    );

    this.httpApi.addRoutes({
      path: '/{proxy+}',
      methods: [apigwv2.HttpMethod.ANY],
      integration,
    });

    this.httpApi.addRoutes({
      path: '/',
      methods: [apigwv2.HttpMethod.ANY],
      integration,
    });

    new cdk.CfnOutput(this, 'ApiUrl', {
      value: this.httpApi.apiEndpoint,
      exportName: `geezee-${stage}-api-url`,
    });

    new cdk.CfnOutput(this, 'LambdaFunctionName', {
      value: this.apiFunction.functionName,
    });
  }
}