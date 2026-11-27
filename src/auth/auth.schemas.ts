import { z } from 'zod';

export const signUpSchema = z.object({
  email: z.email(),
  password: z.string().min(12).max(128),
  givenName: z.string().trim().min(1).max(80).optional(),
  familyName: z.string().trim().min(1).max(80).optional(),
});
export type SignUpDto = z.infer<typeof signUpSchema>;

export const signInSchema = z.object({
  email: z.email(),
  password: z.string().max(128),
});
export type SignInDto = z.infer<typeof signInSchema>;

export const refreshTokenSchema = z.object({
  refreshToken: z.string().min(1),
});
export type RefreshTokenDto = z.infer<typeof refreshTokenSchema>;

export const confirmEmailSchema = z.object({
  email: z.email(),
  code: z.string().trim().min(1),
});
export type ConfirmEmailDto = z.infer<typeof confirmEmailSchema>;

export const emailOnlySchema = z.object({
  email: z.email(),
});
export type EmailOnlyDto = z.infer<typeof emailOnlySchema>;

export const resetPasswordSchema = z.object({
  email: z.email(),
  code: z.string().trim().min(1),
  password: z.string().min(12).max(128),
});
export type ResetPasswordDto = z.infer<typeof resetPasswordSchema>;

export const changePasswordSchema = z.object({
  previousPassword: z.string().max(128),
  proposedPassword: z.string().min(12).max(128),
});
export type ChangePasswordDto = z.infer<typeof changePasswordSchema>;