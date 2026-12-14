import * as cdk from 'aws-cdk-lib';
import * as cloudfront from 'aws-cdk-lib/aws-cloudfront';
import * as origins from 'aws-cdk-lib/aws-cloudfront-origins';
import * as s3 from 'aws-cdk-lib/aws-s3';
import { Construct } from 'constructs';

export type MediaConstructProps = {
  stage: string;
  /** Origins allowed to PUT via presigned URL (browser admin). */
  uploadCorsOrigins: string[];
};

export class MediaConstruct extends Construct {
  public readonly bucket: s3.Bucket;
  public readonly distribution: cloudfront.Distribution;

  constructor(scope: Construct, id: string, props: MediaConstructProps) {
    super(scope, id);

    this.bucket = new s3.Bucket(this, 'MediaBucket', {
      bucketName: `geezee-media-${props.stage}`,
      blockPublicAccess: s3.BlockPublicAccess.BLOCK_ALL,
      encryption: s3.BucketEncryption.S3_MANAGED,
      enforceSSL: true,
      removalPolicy:
        props.stage === 'prod'
          ? cdk.RemovalPolicy.RETAIN
          : cdk.RemovalPolicy.DESTROY,
      autoDeleteObjects: props.stage !== 'prod',
      cors: [
        {
          allowedMethods: [s3.HttpMethods.PUT, s3.HttpMethods.HEAD],
          allowedOrigins: props.uploadCorsOrigins,
          allowedHeaders: ['*'],
          exposedHeaders: ['ETag'],
          maxAge: 3600,
        },
      ],
    });

    const corsPolicy = new cloudfront.ResponseHeadersPolicy(
      this,
      'MediaCorsPolicy',
      {
        responseHeadersPolicyName: `geezee-media-cors-${props.stage}`,
        corsBehavior: {
          accessControlAllowCredentials: false,
          accessControlAllowHeaders: ['*'],
          accessControlAllowMethods: ['GET', 'HEAD', 'OPTIONS'],
          accessControlAllowOrigins: props.uploadCorsOrigins,
          accessControlMaxAge: cdk.Duration.days(1),
          originOverride: true,
        },
      },
    );

    this.distribution = new cloudfront.Distribution(this, 'MediaCdn', {
      comment: `Geezee product media (${props.stage})`,
      priceClass: cloudfront.PriceClass.PRICE_CLASS_100,
      defaultBehavior: {
        origin: origins.S3BucketOrigin.withOriginAccessControl(this.bucket),
        viewerProtocolPolicy: cloudfront.ViewerProtocolPolicy.REDIRECT_TO_HTTPS,
        allowedMethods: cloudfront.AllowedMethods.ALLOW_GET_HEAD_OPTIONS,
        cachePolicy: cloudfront.CachePolicy.CACHING_OPTIMIZED,
        responseHeadersPolicy: corsPolicy,
      },
    });
  }

  get cdnBaseUrl(): string {
    return `https://${this.distribution.distributionDomainName}`;
  }
}