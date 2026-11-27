import * as cdk from 'aws-cdk-lib';
import * as ec2 from 'aws-cdk-lib/aws-ec2';
import * as rds from 'aws-cdk-lib/aws-rds';
import * as secretsmanager from 'aws-cdk-lib/aws-secretsmanager';
import { Construct } from 'constructs';
import { MediaConstruct } from './media-construct';
import {
  publishGezeeSsmSecureString,
  publishGezeeSsmString,
} from './ssm-publish';

/** Shared dev/prod infrastructure: Aurora, media CDN, JWT ref, SSM params for the API. */
export interface GeezeeStackProps extends cdk.StackProps {
  stage: string;
  /** Serverless v2 max ACUs (default 2). */
  maxAcu?: number;
  /**
   * Dev-only: your public IP CIDR (e.g. `203.0.113.10/32`) so drizzle-kit can reach
   * a publicly accessible writer. Omit for private-only clusters.
   */
  migrateAllowCidr?: string;
  /** CORS origins for S3 presigned uploads + CloudFront image GET. */
  mediaCorsOrigins?: string[];
  /** Paystack secret key (`sk_*`) — published to SSM when set (see `infra/aws/.env.secrets`). */
  paystackSecretKey?: string;
  /** Paystack public key (`pk_*`) — optional, published when set. */
  paystackPublicKey?: string;
}

export class GeezeeStack extends cdk.Stack {
  public readonly cluster: rds.DatabaseCluster;
  public readonly jwtSecret: secretsmanager.ISecret;
  public readonly media: MediaConstruct;
  public readonly databaseName = 'geezee';

  constructor(scope: Construct, id: string, props: GeezeeStackProps) {
    super(scope, id, props);

    const {
      stage,
      maxAcu = 2,
      migrateAllowCidr,
      mediaCorsOrigins,
      paystackSecretKey,
      paystackPublicKey,
    } = props;
    const allowPublicMigrate = stage !== 'prod' && Boolean(migrateAllowCidr);

    const vpc = ec2.Vpc.fromLookup(this, 'Vpc', { isDefault: true });

    const engine = rds.DatabaseClusterEngine.auroraPostgres({
      version: rds.AuroraPostgresEngineVersion.VER_16_8,
    });

    const securityGroup = new ec2.SecurityGroup(this, 'DbSecurityGroup', {
      vpc,
      description: `Geezee Aurora (${stage})`,
      allowAllOutbound: true,
    });

    if (allowPublicMigrate && migrateAllowCidr) {
      securityGroup.addIngressRule(
        ec2.Peer.ipv4(migrateAllowCidr),
        ec2.Port.tcp(5432),
        'Operator IP for drizzle-kit migrate',
      );
    }

    // Referenced by name — secret may pre-date this stack (manual bootstrap).
    this.jwtSecret = secretsmanager.Secret.fromSecretNameV2(
      this,
      'JwtSecret',
      `geezee/${stage}/jwt`,
    );

    this.cluster = new rds.DatabaseCluster(this, 'Cluster', {
      engine,
      clusterIdentifier: `geezee-${stage}`,
      vpc,
      vpcSubnets: { subnetType: ec2.SubnetType.PUBLIC },
      securityGroups: [securityGroup],
      defaultDatabaseName: this.databaseName,
      serverlessV2MinCapacity: 0,
      serverlessV2MaxCapacity: maxAcu,
      serverlessV2AutoPauseDuration: cdk.Duration.minutes(5),
      enableDataApi: true,
      writer: rds.ClusterInstance.serverlessV2('Writer', {
        publiclyAccessible: allowPublicMigrate,
      }),
      removalPolicy:
        stage === 'prod'
          ? cdk.RemovalPolicy.RETAIN
          : cdk.RemovalPolicy.DESTROY,
      deletionProtection: stage === 'prod',
    });

    new cdk.CfnOutput(this, 'ClusterArn', {
      value: this.cluster.clusterArn,
      exportName: `geezee-${stage}-db-cluster-arn`,
    });

    new cdk.CfnOutput(this, 'SecretArn', {
      value: this.cluster.secret?.secretArn ?? 'no-secret',
      exportName: `geezee-${stage}-db-secret-arn`,
    });

    new cdk.CfnOutput(this, 'ClusterEndpoint', {
      value: this.cluster.clusterEndpoint.hostname,
    });

    new cdk.CfnOutput(this, 'DatabaseName', {
      value: this.databaseName,
      exportName: `geezee-${stage}-db-name`,
    });

    new cdk.CfnOutput(this, 'JwtSecretArn', {
      value: this.jwtSecret.secretArn,
      exportName: `geezee-${stage}-jwt-secret-arn`,
    });

    const mediaUploadOrigins =
      mediaCorsOrigins ??
      (stage === 'prod'
        ? ['https://geezee.example']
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

    if (!allowPublicMigrate) {
      new cdk.CfnOutput(this, 'MigrateHint', {
        value:
          'Dev: cdk deploy auto-allowlists operator public IP (/32). Override: -c migrateAllowCidr=… or CDK_SKIP_OPERATOR_IP=true',
      });
    }

    publishGezeeSsmString(
      this,
      'SsmClusterArn',
      stage,
      'db/cluster-arn',
      this.cluster.clusterArn,
    );
    publishGezeeSsmString(
      this,
      'SsmDbSecretArn',
      stage,
      'db/secret-arn',
      this.cluster.secret?.secretArn ?? 'no-secret',
    );
    publishGezeeSsmString(
      this,
      'SsmDbName',
      stage,
      'db/name',
      this.databaseName,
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
      publishGezeeSsmSecureString(
        this,
        'SsmPaystackSecretKey',
        stage,
        'paystack/secret-key',
        paystackSecretKey.trim(),
        'Paystack secret key for Geezee API',
      );
    }
    if (paystackPublicKey?.trim()) {
      publishGezeeSsmSecureString(
        this,
        'SsmPaystackPublicKey',
        stage,
        'paystack/public-key',
        paystackPublicKey.trim(),
        'Paystack public key (optional)',
      );
    }
  }

  get clusterArn(): string {
    return this.cluster.clusterArn;
  }

  get secretArn(): string {
    if (!this.cluster.secret) {
      throw new Error('Database cluster has no Secrets Manager secret');
    }
    return this.cluster.secret.secretArn;
  }
}