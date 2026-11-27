import type { INestApplication } from '@nestjs/common';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';

export function shouldExposeOpenApi(): boolean {
  if (process.env.ENABLE_SWAGGER === 'true') return true;
  if (process.env.ENABLE_SWAGGER === 'false') return false;
  const stage = process.env.STAGE ?? 'dev';
  return stage !== 'prod';
}

export function setupOpenApi(app: INestApplication): void {
  if (!shouldExposeOpenApi()) return;

  const config = new DocumentBuilder()
    .setTitle('Geezee API')
    .setDescription(
      'NestJS storefront API — catalog, auth, health. Production runs on AWS Lambda + HTTP API.',
    )
    .setVersion('0.1.0')
    .addBearerAuth(
      { type: 'http', scheme: 'bearer', bearerFormat: 'JWT' },
      'access-token',
    )
    .addSecurityRequirements('access-token')
    .addTag('health')
    .addTag('catalog')
    .addTag('auth')
    .addTag('admin')
    .build();

  const document = SwaggerModule.createDocument(app, config);
  SwaggerModule.setup('docs', app, document, {
    jsonDocumentUrl: 'docs/openapi.json',
  });
}