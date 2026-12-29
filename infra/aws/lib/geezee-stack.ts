import * as cdk from 'aws-cdk-lib';
import * as ec2 from 'aws-cdk-lib/aws-ec2';
import * as rds from 'aws-cdk-lib/aws-rds';
import * as secretsmanager from 'aws-cdk-lib/aws-secretsmanager';
import { Construct } from 'constructs';
import { MediaConstruct } from './media-construct';
import { publishGezeeSsmString } from './ssm-publish';

/** Shared dev/prod infrastructure: RDS Postgres, media CDN, JWT ref, SSM params. */
export interface GeezeeStackProps extends cdk.StackProps {
  stage: string;
  /** CORS origins for S3 presigned uploads + CloudFront image GET. */
  mediaCorsOrigins?: string[];
  /** Paystack restricted API key (`rk_*`, e.g. dashboard key “Geezee API”) — published to SSM when set. */
  paystackSecretKey?: string;
  /** Webhook signing secret (`whsec_*`) — verifies Paystack-Signature on webhooks. */
  paystackWebhookSigningSecret?: string;
}

export class GeezeeStack extends cdk.Stack {
  public readonly jwtSecret: secretsmanager.ISecret;
  public readonly databaseSecret: secretsmanager.ISecret;
  public readonly database: rds.DatabaseInstance;
  public readonly media: MediaConstruct;
  public readonly databaseName = 'geezee';

  constructor(scope: Construct, id: string, props: GeezeeStackProps) {
    super(scope, id, props);

    const { stage, mediaCorsOrigins, paystackSecretKey, paystackWebhookSigningSecret } =
      props;

    const vpc = ec2.Vpc.fromLookup(this, 'Vpc', { isDefault: true });

    const dbSecurityGroup = new ec2.SecurityGroup(this, 'DbSecurityGroup', {
      vpc,
      description: `Geezee RDS Postgres (${stage})`,
      allowAllOutbound: true,
    });

    /**
     * Lambda runs outside a VPC — connect via public RDS endpoint + TLS.
     * Restrict at the application layer (strong password, SSL).
     */
    dbSecurityGroup.addIngressRule(
      ec2.Peer.anyIpv4(),
      ec2.Port.tcp(5432),
      'TLS Postgres (Lambda + operators)',
    );

    this.jwtSecret = secretsmanager.Secret.fromSecretNameV2(
      this,
      'JwtSecret',
      `geezee/${stage}/jwt`,
    );

    this.database = new rds.DatabaseInstance(this, 'Postgres', {
      engine: rds.DatabaseInstanceEngine.postgres({
        version: rds.PostgresEngineVersion.VER_16_13,
      }),
      storageEncrypted: true,
      instanceType: ec2.InstanceType.of(
        ec2.InstanceClass.T4G,
        ec2.InstanceSize.MICRO,
      ),
      vpc,
      vpcSubnets: { subnetType: ec2.SubnetType.PUBLIC },
      securityGroups: [dbSecurityGroup],
      publiclyAccessible: true,
      credentials: rds.Credentials.fromGeneratedSecret('geezee', {
        secretName: `geezee/${stage}/database`,
      }),
      databaseName: this.databaseName,
      allocatedStorage: 20,
      storageType: rds.StorageType.GP3,
      multiAz: false,
      backupRetention:
        stage === 'prod'
          ? cdk.Duration.days(7)
          : cdk.Duration.days(1),
      removalPolicy:
        stage === 'prod'
          ? cdk.RemovalPolicy.RETAIN
          : cdk.RemovalPolicy.DESTROY,
      deletionProtection: stage === 'prod',
      instanceIdentifier: `geezee-${stage}`,
      autoMinorVersionUpgrade: true,
    });

    if (!this.database.secret) {
      throw new Error('RDS instance must have a Secrets Manager secret');
    }
    this.databaseSecret = this.database.secret;

    new cdk.CfnOutput(this, 'JwtSecretArn', {
      value: this.jwtSecret.secretArn,
      exportName: `geezee-${stage}-jwt-secret-arn`,
    });

    new cdk.CfnOutput(this, 'DatabaseSecretArn', {
      value: this.databaseSecret.secretArn,
      exportName: `geezee-${stage}-database-secret-arn`,
    });

    new cdk.CfnOutput(this, 'DatabaseEndpoint', {
      value: this.database.dbInstanceEndpointAddress,
    });

    new cdk.CfnOutput(this, 'DatabaseName', {
      value: this.databaseName,
      exportName: `geezee-${stage}-db-name`,
    });

    const mediaUploadOrigins =
      mediaCorsOrigins ??
      (stage === 'prod'
        ? ['https://geezeehairs.com', 'https://www.geezeehairs.com']
        : [
            'http://localhost:3000',
            'https://dev.d25g2ul96gjuuh.amplifyapp.com',
          ]);

    this.media = new MediaConstruct(this, 'Media', {
      stage,
      uploadCorsOrigins: mediaUploadOrigins,
    });

    new cdk.CfnOutput(this, 'MediaBucketName', {
      value: this.media.bucket.bucketName,
      exportName: `geezee-${stage}-media-bucket`,
    });

    new cdk.CfnOutput(this, 'MediaBucketArn', {
      value: this.media.bucket.bucketArn,
    });

    new cdk.CfnOutput(this, 'MediaCdnDomainName', {
      value: this.media.distribution.distributionDomainName,
      exportName: `geezee-${stage}-media-cdn-domain`,
    });

    new cdk.CfnOutput(this, 'MediaCdnBaseUrl', {
      value: this.media.cdnBaseUrl,
      exportName: `geezee-${stage}-media-cdn-base-url`,
    });

    publishGezeeSsmString(
      this,
      'SsmDatabaseSecretArn',
      stage,
      'db/secret-arn',
      this.databaseSecret.secretArn,
    );

    publishGezeeSsmString(
      this,
      'SsmMediaBucketName',
      stage,
      'media/bucket-name',
      this.media.bucket.bucketName,
    );
    publishGezeeSsmString(
      this,
      'SsmMediaBucketArn',
      stage,
      'media/bucket-arn',
      this.media.bucket.bucketArn,
    );
    publishGezeeSsmString(
      this,
      'SsmMediaCdnBaseUrl',
      stage,
      'media/cdn-base-url',
      this.media.cdnBaseUrl,
    );

    if (paystackSecretKey?.trim()) {
      publishGezeeSsmString(
        this,
        'SsmPaystackSecretKey',
        stage,
        'paystack/secret-key',
        paystackSecretKey.trim(),
        'Paystack restricted API key (rk_*) for Geezee API',
      );
    }
    if (paystackWebhookSigningSecret?.trim()) {
      publishGezeeSsmString(
        this,
        'SsmPaystackWebhookSigningSecret',
        stage,
        'paystack/webhook-signing-secret',
        paystackWebhookSigningSecret.trim(),
        'Paystack webhook signing secret (whsec_*)',
      );
    }
  }
}