import { Injectable } from '@nestjs/common';
import { AdminTemplatesService } from '../admin/templates/admin-templates.service.js';
import { EmailDeliveryService } from './email-delivery.service.js';

@Injectable()
export class TransactionalEmailService {
  constructor(
    private readonly templates: AdminTemplatesService,
    private readonly delivery: EmailDeliveryService,
  ) {}

  async sendTemplate(
    templateCode:
      | 'email_verification'
      | 'password_reset'
      | 'order_confirmation'
      | 'product_drop',
    to: string,
    variables: Record<string, string>,
  ): Promise<void> {
    if (process.env.EMAIL_ENABLED !== 'true') {
      return;
    }

    try {
      const rendered = await this.templates.previewEmailTemplate(
        templateCode,
        variables,
      );
      if (!('subject' in rendered) || !rendered.html) {
        return;
      }
      await this.delivery.send({
        to,
        subject: rendered.subject,
        text: rendered.text ?? '',
        html: rendered.html,
      });
    } catch (err) {
      console.warn('Template email failed', { templateCode, to, err });
    }
  }

  async sendOrderConfirmation(
    to: string,
    variables: Record<string, string>,
  ): Promise<void> {
    await this.sendTemplate('order_confirmation', to, variables);
  }

  sendTemplateSafe(
    templateCode:
      | 'email_verification'
      | 'password_reset'
      | 'order_confirmation'
      | 'product_drop',
    to: string,
    variables: Record<string, string>,
  ): void {
    this.sendTemplate(templateCode, to, variables).catch(() => undefined);
  }
}