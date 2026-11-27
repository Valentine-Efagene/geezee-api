import {
  SendEmailCommand,
  SESv2Client,
  type SendEmailCommandInput,
} from '@aws-sdk/client-sesv2';
import { Injectable, Logger } from '@nestjs/common';

export type OutboundEmail = {
  to: string;
  subject: string;
  text: string;
  html: string;
};

@Injectable()
export class EmailDeliveryService {
  private readonly logger = new Logger(EmailDeliveryService.name);
  private ses?: SESv2Client;

  private enabled(): boolean {
    return process.env.EMAIL_ENABLED === 'true';
  }

  private fromAddress(): string {
    return (
      process.env.EMAIL_FROM ??
      'Geezee <noreply@mail.valentyne.net>'
    );
  }

  private replyTo(): string | undefined {
    return process.env.EMAIL_REPLY_TO || undefined;
  }

  async send(message: OutboundEmail): Promise<void> {
    if (!this.enabled()) {
      return;
    }

    const input: SendEmailCommandInput = {
      FromEmailAddress: this.fromAddress(),
      Destination: { ToAddresses: [message.to] },
      ReplyToAddresses: this.replyTo() ? [this.replyTo()!] : undefined,
      Content: {
        Simple: {
          Subject: { Data: message.subject, Charset: 'UTF-8' },
          Body: {
            Text: { Data: message.text, Charset: 'UTF-8' },
            Html: { Data: message.html, Charset: 'UTF-8' },
          },
        },
      },
    };

    if (!this.ses) {
      this.ses = new SESv2Client({
        region: process.env.AWS_REGION ?? 'us-east-1',
      });
    }

    await this.ses.send(new SendEmailCommand(input));
  }

  /** Best-effort; keeps auth flows working if SES fails. */
  sendSafe(message: OutboundEmail): void {
    this.send(message).catch((err) => {
      this.logger.warn('SES send failed', {
        to: message.to,
        subject: message.subject,
        err,
      });
    });
  }
}