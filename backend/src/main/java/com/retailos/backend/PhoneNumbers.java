package com.retailos.backend;

public final class PhoneNumbers {
    private PhoneNumbers() {}
    public static final String PATTERN = "[0-9]{10}|\\([0-9]{3}\\)-[0-9]{3}-[0-9]{4}|[0-9]{3}-[0-9]{3}-[0-9]{4}";
    public static String format(String phone) {
        String digits=phone.replaceAll("[^0-9]", "");
        if(digits.length()!=10) throw new IllegalArgumentException("Phone number must contain exactly 10 digits");
        return "("+digits.substring(0,3)+")-"+digits.substring(3,6)+"-"+digits.substring(6);
    }
}
