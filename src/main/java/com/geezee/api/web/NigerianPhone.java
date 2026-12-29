package com.geezee.api.web;

/** Nigerian numbers stored as E.164 {@code +234XXXXXXXXXX}. Accepts 080…, 234…, +234…, and spaced forms. */
public final class NigerianPhone {
    private NigerianPhone() {}

    public static String require(String phone) {
        String normalized = normalize(phone);
        if (normalized == null) throw new BadRequestException("Enter a valid Nigerian phone number");
        return normalized;
    }

    public static String optional(String phone) {
        if (phone == null || phone.isBlank()) return null;
        return require(phone);
    }

    /** {@code +234} plus a 10-digit national number, or null when the value is not a Nigerian number. */
    public static String normalize(String phone) {
        if (phone == null) return null;
        String digits = phone.replaceAll("\\D", "");
        if (digits.startsWith("2340") && digits.length() == 14) digits = digits.substring(4);
        else if (digits.startsWith("234") && digits.length() == 13) digits = digits.substring(3);
        else if (digits.startsWith("0") && digits.length() == 11) digits = digits.substring(1);
        if (digits.length() != 10 || digits.charAt(0) == '0') return null;
        return "+234" + digits;
    }

    public static boolean same(String left, String right) {
        String a = normalize(left), b = normalize(right);
        if (a != null && b != null) return a.equals(b);
        if (left == null || right == null) return false;
        return left.replaceAll("\\D", "").equals(right.replaceAll("\\D", ""));
    }
}
