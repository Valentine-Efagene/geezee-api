import * as cdk from 'aws-cdk-lib';
import * as route53 from 'aws-cdk-lib/aws-route53';
import * as ses from 'aws-cdk-lib/aws-ses';
import { Construct } from 'constructs';
import { publishGezeeSsmString } from './ssm-publish';

export interface GeezeeEmailStackProps extends cdk.StackProps {
  stage: string;
  /** Apex domain in Route53 (e.g. geezeehairs.com). */
  apexDomain: string;
  /** Subdomain for SES (default mail → mail.geezeehairs.com). */
  mailSubdomain?: string;
  /** Local part for suggested From (default noreply). */
  fromLocalPart?: string;
  dmarcReportEmail?: string;
}

/**
 * SES domain identity + Route53 DKIM, SPF on mail subdomain, DMARC on apex.
 * Deploy in us-east-1 (Lambda SES sends).
 */
export class GeezeeEmailStack extends cdk.Stack {
  public readonly sendingDomain: string;
  public readonly fromAddress: string;

  constructor(scope: Construct, id: string, props: GeezeeEmailStackProps) {
    super(scope, id, props);

    const mailSub = props.mailSubdomain ?? 'mail';
    const local = props.fromLocalPart ?? 'noreply';
    this.sendingDomain = `${mailSub}.${props.apexDomain}`;
    this.fromAddress = `${local}@${this.sendingDomain}`;

    const zone = route53.HostedZone.fromLookup(this, 'ApexZone', {
      domainName: props.apexDomain,
    });

    const identity = new ses.EmailIdentity(this, 'MailIdentity', {
      identity: ses.Identity.domain(this.sendingDomain),
      dkimSigning: true,
    });

    const dkimNames = [
      identity.dkimDnsTokenName1,
      identity.dkimDnsTokenName2,
      identity.dkimDnsTokenName3,
    ];
    const dkimValues = [
      identity.dkimDnsTokenValue1,
      identity.dkimDnsTokenValue2,
      identity.dkimDnsTokenValue3,
    ];

    dkimNames.forEach((tokenName, index) => {
      new route53.CfnRecordSet(this, `DkimRecord${index}`, {
        hostedZoneId: zone.hostedZoneId,
        name: cdk.Fn.join('', [tokenName, '.']),
        type: 'CNAME',
        ttl: '1800',
        resourceRecords: [cdk.Fn.join('', [dkimValues[index], '.'])],
      });
    });

    new route53.TxtRecord(this, 'MailSpf', {
      zone,
      recordName: mailSub,
      ttl: cdk.Duration.minutes(5),
      values: ['v=spf1 include:amazonses.com ~all'],
    });

    const dmarcEmail =
      props.dmarcReportEmail ?? 'efagenevalentine@gmail.com';
    new route53.TxtRecord(this, 'Dmarc', {
      zone,
      recordName: '_dmarc',
      ttl: cdk.Duration.minutes(5),
      values: [`v=DMARC1; p=none; rua=mailto:${dmarcEmail}`],
    });

    new cdk.CfnOutput(this, 'SendingDomain', {
      value: this.sendingDomain,
      exportName: `geezee-email-sending-domain`,
    });

    const fromHeader = `Geezee <${this.fromAddress}>`;

    new cdk.CfnOutput(this, 'SuggestedFromAddress', {
      value: fromHeader,
      description: 'Also in SSM /geezee/{stage}/email/from-address',
      exportName: `geezee-email-from`,
    });

    publishGezeeSsmString(
      this,
      'SsmEmailFrom',
      props.stage,
      'email/from-address',
      fromHeader,
    );
    publishGezeeSsmString(
      this,
      'SsmEmailSendingDomain',
      props.stage,
      'email/sending-domain',
      this.sendingDomain,
    );
  }
}