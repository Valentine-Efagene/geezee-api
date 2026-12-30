import { App, CfnOutput, Duration, RemovalPolicy, Stack, Tags } from 'aws-cdk-lib';
import * as ec2 from 'aws-cdk-lib/aws-ec2';
import * as iam from 'aws-cdk-lib/aws-iam';
import * as s3 from 'aws-cdk-lib/aws-s3';

/** The server powers off after this long whatever happens, and powering off terminates it. Also in runner.sh. */
const MAX_HOURS = 3;

/** Shares nothing with Geezee's production stacks. Costs nothing while no server runs, apart from a week of results. */
const app = new App();
const stack = new Stack(app, 'GeezeeTestRunner', {
  env: { account: process.env.CDK_DEFAULT_ACCOUNT, region: 'us-east-1' },
  description: 'One temporary spot server that runs the Geezee tests. Not part of production.',
});
Tags.of(stack).add('Project', 'geezee-test-runner');

const runs = new s3.Bucket(stack, 'Runs', {
  blockPublicAccess: s3.BlockPublicAccess.BLOCK_ALL,
  encryption: s3.BucketEncryption.S3_MANAGED,
  enforceSSL: true,
  lifecycleRules: [{ expiration: Duration.days(7), abortIncompleteMultipartUploadAfter: Duration.days(1) }],
  removalPolicy: RemovalPolicy.DESTROY,
});

const vpc = new ec2.Vpc(stack, 'Vpc', {
  // Named, so building the stack needs no questions to AWS. More zones, more chance of a spot server.
  availabilityZones: ['us-east-1a', 'us-east-1b', 'us-east-1c'],
  natGateways: 0,
  restrictDefaultSecurityGroup: false,
  subnetConfiguration: [{ name: 'public', subnetType: ec2.SubnetType.PUBLIC, mapPublicIpOnLaunch: true }],
});
const noInbound = new ec2.SecurityGroup(stack, 'NoInbound', { vpc, description: 'Geezee test runner: no inbound traffic' });

// Only its own bucket. Not AmazonSSMManagedInstanceCore: that can read every SSM parameter in the account, and
// Geezee's live Paystack key is one of them.
const role = new iam.Role(stack, 'Role', { assumedBy: new iam.ServicePrincipal('ec2.amazonaws.com') });
runs.grantReadWrite(role, 'runs/*');

const userData = ec2.UserData.forLinux();
userData.addCommands(
  `shutdown -P +${MAX_HOURS * 60}`,
  'export HOME=/root DEBIAN_FRONTEND=noninteractive',
  'TOKEN=$(curl -sX PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 300")',
  'RUN=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/tags/instance/RunId)',
  'apt-get update -q && apt-get install -yq unzip',
  'curl -fsSL https://awscli.amazonaws.com/awscli-exe-linux-aarch64.zip -o /tmp/aws.zip && unzip -q /tmp/aws.zip -d /tmp && /tmp/aws/install',
  `aws s3 cp "s3://${runs.bucketName}/runs/$RUN/worker.sh" /root/worker.sh`,
  `bash /root/worker.sh "s3://${runs.bucketName}/runs/$RUN" > /root/worker.log 2>&1`,
  'shutdown -P now',
);

const template = new ec2.LaunchTemplate(stack, 'Server', {
  instanceType: new ec2.InstanceType('m7g.2xlarge'),
  machineImage: ec2.MachineImage.fromSsmParameter(
    '/aws/service/canonical/ubuntu/server/24.04/stable/current/arm64/hvm/ebs-gp3/ami-id',
    { os: ec2.OperatingSystemType.LINUX },
  ),
  securityGroup: noInbound,
  role,
  userData,
  requireImdsv2: true,
  // Containers are one network hop further away, so they cannot ask for the server's AWS keys.
  httpPutResponseHopLimit: 1,
  instanceMetadataTags: true,
  instanceInitiatedShutdownBehavior: ec2.InstanceInitiatedShutdownBehavior.TERMINATE,
  spotOptions: { requestType: ec2.SpotRequestType.ONE_TIME, interruptionBehavior: ec2.SpotInstanceInterruption.TERMINATE },
  blockDevices: [
    { deviceName: '/dev/sda1', volume: ec2.BlockDeviceVolume.ebs(60, { volumeType: ec2.EbsDeviceVolumeType.GP3, encrypted: true, deleteOnTermination: true }) },
  ],
});

new CfnOutput(stack, 'Bucket', { value: runs.bucketName });
new CfnOutput(stack, 'TemplateId', { value: template.launchTemplateId ?? '' });
new CfnOutput(stack, 'Subnets', { value: vpc.publicSubnets.map((s) => s.subnetId).join(',') });
