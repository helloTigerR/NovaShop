package com.novashop.identity.infrastructure.outbox;

import java.security.SecureRandom;

/**
 * 极简 ULID（Crockford Base32，26 位），用于 CloudEvents 信封 id。
 * 与 contracts/events/schemas/envelope.json 的 `^[0-9A-Z]{26}$` 约束一致。
 * 结构：前 10 字符 = 48 位毫秒时间戳，后 16 字符 = 80 位随机数。
 */
final class Ulid {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private Ulid() {
    }

    static String next() {
        StringBuilder out = new StringBuilder(26);

        long time = System.currentTimeMillis();
        char[] timeChars = new char[10];
        for (int i = 9; i >= 0; i--) {
            timeChars[i] = ALPHABET[(int) (time & 0x1F)];
            time >>>= 5;
        }
        out.append(timeChars);

        byte[] random = new byte[10];
        RANDOM.nextBytes(random);
        int bitBuffer = 0;
        int bitCount = 0;
        int idx = 0;
        for (int i = 0; i < 16; i++) {
            while (bitCount < 5) {
                bitBuffer = (bitBuffer << 8) | (random[idx++] & 0xFF);
                bitCount += 8;
            }
            bitCount -= 5;
            out.append(ALPHABET[(bitBuffer >>> bitCount) & 0x1F]);
        }
        return out.toString();
    }
}
