import * as acm from 'aws-cdk-lib/aws-certificatemanager';
import * as apigwv2 from 'aws-cdk-lib/aws-apigatewayv2';
import * as cdk from 'aws-cdk-lib';
import * as route53 from 'aws-cdk-lib/aws-route53';
import { Construct } from 'constructs';
import { publishGezeeSsmString } from './ssm-publish';

export interface GeezeeApiDomainStackProps extends cdk.StackProps {
  stage: string;
  /** Route53 apex (e.g. geezeehairs.com). */
  apexDomain: string;
  /** API hostname label (default `api` → api.geezeehairs.com). */
  apiSubdomain?: string;
  /** HTTP API id from Serverless (`sls info` / execute-api hostname prefix). */
  httpApiId: string;
}

/**
 * Custom domain for the Serverless HTTP API: ACM + API Gateway v2 + Route53 alias.
 */
export class GeezeeApiDomainStack extends cdk.Stack {
  public readonly apiBaseUrl: string;

  constructor(scope: Construct, id: string, props: GeezeeApiDomainStackProps) {
    super(scope, id, props);

    const sub = props.apiSubdomain ?? 'api';
    const fqdn = `${sub}.${props.apexDomain}`;
    this.apiBaseUrl = `https://${fqdn}`;

    const zone = route53.HostedZone.fromLookup(this, 'ApexZone', {
      domainName: props.apexDomain,
    });

    const cert = new acm.Certificate(this, 'Cert', {
      domainName: fqdn,
      validation: acm.CertificateValidation.fromDns(zone),
    });

    const domain = new apigwv2.CfnDomainName(this, 'Domain', {
      domainName: fqdn,
      domainNameConfigurations: [
        {
          certificateArn: cert.certificateArn,
          endpointType: 'REGIONAL',
          securityPolicy: 'TLS_1_2',
        },
      ],
    });

    new apigwv2.CfnApiMapping(this, 'Mapping', {
      apiId: props.httpApiId,
      domainName: domain.ref,
      stage: '$default',
    });

    new route53.CfnRecordSet(this, 'ApiAliasA', {
      hostedZoneId: zone.hostedZoneId,
      name: fqdn,
      type: 'A',
      aliasTarget: {
        dnsName: domain.attrRegionalDomainName,
        hostedZoneId: domain.attrRegionalHostedZoneId,
        evaluateTargetHealth: false,
      },
    });

    new route53.CfnRecordSet(this, 'ApiAliasAAAA', {
      hostedZoneId: zone.hostedZoneId,
      name: fqdn,
      type: 'AAAA',
      aliasTarget: {
        dnsName: domain.attrRegionalDomainName,
        hostedZoneId: domain.attrRegionalHostedZoneId,
        evaluateTargetHealth: false,
      },
    });

    new cdk.CfnOutput(this, 'ApiBaseUrl', {
      value: this.apiBaseUrl,
      description: 'Set Amplify NEXT_PUBLIC_API_URL and Paystack webhook to this origin (no trailing slash)',
      exportName: `geezee-${props.stage}-api-base-url`,
    });

    new cdk.CfnOutput(this, 'PaystackWebhookUrl', {
      value: `${this.apiBaseUrl}/webhooks/paystack`,
    });

    publishGezeeSsmString(
      this,
      'SsmApiBaseUrl',
      props.stage,
      'api/base-url',
      this.apiBaseUrl,
      'Public HTTPS origin for Geezee API (custom domain)',
    );
  }
}