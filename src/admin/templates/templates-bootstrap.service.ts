import { Injectable, Logger, type OnModuleInit } from '@nestjs/common';
import { AdminTemplatesService } from './admin-templates.service.js';

@Injectable()
export class TemplatesBootstrapService implements OnModuleInit {
  private readonly logger = new Logger(TemplatesBootstrapService.name);

  constructor(private readonly templates: AdminTemplatesService) {}

  async onModuleInit(): Promise<void> {
    try {
      await this.templates.seedDefaults();
      this.logger.log('Email and document templates ensured');
    } catch (err) {
      this.logger.error('Template seed failed', err);
      throw err;
    }
  }
}