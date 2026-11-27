process.env.NODE_ENV = 'test';
process.env.STAGE = 'test';
process.env.JWT_SECRET = 'test-jwt-secret-32-characters!!!';
process.env.DATABASE_URL = 'postgresql://127.0.0.1:5432/geezee_e2e';
process.env.CORS_ORIGINS = 'http://localhost:3000';
process.env.AUTH_REQUIRE_EMAIL_VERIFICATION = 'false';
process.env.ENABLE_SWAGGER = 'false';