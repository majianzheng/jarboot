package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Random;

/**
 * AesUtils v2(GCM) 格式细节：前缀、IV 长度、篡改/截断/坏 base64/错误密钥、旧 ECB 兼容、非 ASCII 内容。
 */
public class AesUtilsV2FormatTest {
    private static final String KEY = "0123456789abcdef";
    private static final String OTHER_KEY = "fedcba9876543210";
    private static final String LEGACY_ALGORITHM = "AES/ECB/PKCS5Padding";

    private static String legacyEncrypt(String content, String key) throws Exception {
        Cipher cipher = Cipher.getInstance(LEGACY_ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"));
        return Base64.getEncoder().encodeToString(cipher.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }

    private static void assertJarbootFailure(String input) {
        try {
            AesUtils.decrypt(input, KEY);
            Assert.fail("should fail: " + input);
        } catch (JarbootException expected) {
            // ok
        }
    }

    @Test
    public void v2CiphertextLayoutIsPrefixIvCiphertextTag() {
        String encrypted = AesUtils.encrypt("hello", KEY);
        Assert.assertTrue(encrypted.startsWith("v2:"));
        byte[] raw = Base64.getDecoder().decode(encrypted.substring(3));
        // 12 字节 IV + 5 字节明文 + 16 字节 GCM tag
        Assert.assertEquals(12 + 5 + 16, raw.length);
        Assert.assertEquals("hello", AesUtils.decrypt(encrypted, KEY));
        // encryptToBytes 的输出可直接用 decryptByBytes 解密
        Assert.assertEquals("hello", AesUtils.decryptByBytes(AesUtils.encryptToBytes("hello", KEY), KEY));
    }

    @Test
    public void truncatedOrMalformedV2CiphertextIsRejected() {
        byte[] ivOnly = new byte[12];
        new Random(1).nextBytes(ivOnly);
        // 只有 IV：不足一个完整密文
        assertJarbootFailure("v2:" + Base64.getEncoder().encodeToString(ivOnly));
        // 篡改 tag（最后一个字节）
        String encrypted = AesUtils.encrypt("secret", KEY);
        byte[] raw = Base64.getDecoder().decode(encrypted.substring(3));
        raw[raw.length - 1] ^= 0x01;
        assertJarbootFailure("v2:" + Base64.getEncoder().encodeToString(raw));
        // 篡改 IV
        raw = Base64.getDecoder().decode(encrypted.substring(3));
        raw[0] ^= 0x01;
        assertJarbootFailure("v2:" + Base64.getEncoder().encodeToString(raw));
        // 坏 base64、空载荷、非 base64 字符
        assertJarbootFailure("v2:not-base64!!");
        assertJarbootFailure("v2:");
        assertJarbootFailure("v2:@@@");
    }

    @Test
    public void decryptByBytesGuardsMinimumLength() {
        try {
            AesUtils.decryptByBytes(new byte[11], KEY);
            Assert.fail("11 bytes must be rejected");
        } catch (JarbootException e) {
            Assert.assertEquals("Invalid ciphertext!", e.getMessage());
        }
        try {
            AesUtils.decryptByBytes(null, KEY);
            Assert.fail("null must be rejected");
        } catch (JarbootException e) {
            Assert.assertEquals("Invalid ciphertext!", e.getMessage());
        }
        // 恰好 12 字节（仅 IV）会进入 GCM 解密并失败，而不是越界
        try {
            AesUtils.decryptByBytes(new byte[12], KEY);
            Assert.fail("iv-only must be rejected");
        } catch (JarbootException e) {
            // ok
        }
    }

    @Test
    public void wrongKeyIsRejectedForBothFormats() throws Exception {
        String encrypted = AesUtils.encrypt("secret", KEY);
        try {
            AesUtils.decrypt(encrypted, OTHER_KEY);
            Assert.fail("wrong key must be rejected");
        } catch (JarbootException expected) {
            Assert.assertTrue("GCM tag mismatch expected: " + expected.getMessage(),
                    expected.getMessage() != null && expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("tag mismatch"));
        }
        // 历史 ECB 无认证：错误密钥要么解出乱码、要么 padding 校验失败抛异常，都不会得到原文
        String legacy = legacyEncrypt("secret", KEY);
        try {
            Assert.assertNotEquals("secret", AesUtils.decrypt(legacy, OTHER_KEY));
        } catch (JarbootException expected) {
            // ok
        }
        // 非法长度密钥
        try {
            AesUtils.encrypt("x", "short-key");
            Assert.fail("invalid key length must be rejected");
        } catch (JarbootException expected) {
            // ok
        }
    }

    @Test
    public void legacyEcbCiphertextStillDecryptsButNewEncryptIsNeverLegacy() throws Exception {
        Assert.assertEquals("legacy 内容", AesUtils.decrypt(legacyEncrypt("legacy 内容", KEY), KEY));
        String now = AesUtils.encrypt("legacy 内容", KEY);
        Assert.assertNotEquals(legacyEncrypt("legacy 内容", KEY), now);
        Assert.assertTrue(now.startsWith("v2:"));
        // 前缀区分大小写：非 "v2:" 前缀一律按历史格式处理（这里 base64 解码失败）
        assertJarbootFailure("V2:" + now.substring(3));
    }

    @Test
    public void unicodeLongAndBinaryLikeContentRoundTrip() {
        for (String content : new String[]{"", "中文 🚀 café", "line1\r\nline2\ttab", "\u0000\u0001ctrl",
                repeat('x', 100_000), "{\"k\":\"v\",\"n\":[1,2,3]}"}) {
            String encrypted = AesUtils.encrypt(content, KEY);
            Assert.assertEquals(content, AesUtils.decrypt(encrypted, KEY));
        }
    }

    @Test
    public void sameContentEncryptsDifferentlyEachTime() {
        String a = AesUtils.encrypt("same", KEY);
        String b = AesUtils.encrypt("same", KEY);
        Assert.assertNotEquals(a, b);
        byte[] ivA = Arrays.copyOfRange(Base64.getDecoder().decode(a.substring(3)), 0, 12);
        byte[] ivB = Arrays.copyOfRange(Base64.getDecoder().decode(b.substring(3)), 0, 12);
        Assert.assertFalse(Arrays.equals(ivA, ivB));
        // 自行按 v2 布局用其它 IV 加密的内容也能解（IV 完全来自密文）
        try {
            byte[] iv = new byte[12];
            new Random(42).nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "AES"), new GCMParameterSpec(128, iv));
            byte[] enc = cipher.doFinal("manual".getBytes(StandardCharsets.UTF_8));
            byte[] out = Arrays.copyOf(iv, iv.length + enc.length);
            System.arraycopy(enc, 0, out, iv.length, enc.length);
            Assert.assertEquals("manual", AesUtils.decrypt("v2:" + Base64.getEncoder().encodeToString(out), KEY));
        } catch (JarbootException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String repeat(char c, int n) {
        char[] chars = new char[n];
        Arrays.fill(chars, c);
        return new String(chars);
    }
}
