import * as cdk from 'aws-cdk-lib';
import * as ec2 from 'aws-cdk-lib/aws-ec2';
import * as rds from 'aws-cdk-lib/aws-rds';
import { Construct } from 'constructs';

/** Aurora + Secrets Manager for Geezee (Data API enabled; no RDS Proxy). */
export interface GeezeeDatabaseStackProps extends cdk.StackProps {
  stage: string;
  /** Serverless v2 max ACUs (default 2). */
  maxAcu?: number;
  /**
   * Dev-only: your public IP CIDR (e.g. `203.0.113.10/32`) so drizzle-kit can reach
   * a publicly accessible writer. Omit for private-only clusters.
   */
  migrateAllowCidr?: string;
}

export class GeezeeDatabaseStack extends cdk.Stack {
  public readonly cluster: rds.DatabaseCluster;
  public readonly databaseName = 'geezee';

  constructor(scope: Construct, id: string, props: GeezeeDatabaseStackProps) {
    super(scope, id, props);

    const { stage, maxAcu = 2, migrateAllowCidr } = props;
    const allowPublicMigrate = stage !== 'prod' && Boolean(migrateAllowCidr);

    const vpc = ec2.Vpc.fromLookup(this, 'Vpc', { isDefault: true });

    const engine = rds.DatabaseClusterEngine.auroraPostgres({
      version: rds.AuroraPostgresEngineVersion.VER_16_6,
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
    });

    if (!allowPublicMigrate) {
      new cdk.CfnOutput(this, 'MigrateHint', {
        value:
          'Set -c migrateAllowCidr=<your-ip>/32 on dev, redeploy Db stack, then npm run db:migrate:aws',
      });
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