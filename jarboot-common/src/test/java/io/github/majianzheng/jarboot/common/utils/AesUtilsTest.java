package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * AesUtils 单元测试：新版GCM格式加解密、历史ECB格式兼容解密
 */
public class AesUtilsTest {
    static {
        // 密钥文件位于 ${JARBOOT_HOME}/.cache/secretKey16，测试时指向临时目录
        System.setProperty("JARBOOT_HOME", createTempHome());
    }

    private static String createTempHome() {
        try {
            return java.nio.file.Files.createTempDirectory("jarboot-aes-test").toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String KEY = "0123456789abcdef";
    private static final String LEGACY_ALGORITHM = "AES/ECB/PKCS5Padding";

    /**
     * 模拟历史版本加密逻辑（AES/ECB/PKCS5Padding + base64），生成一份旧格式的密文
     */
    private static String legacyEncrypt(String content, String key) throws Exception {
        Cipher cipher = Cipher.getInstance(LEGACY_ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"));
        return Base64.getEncoder().encodeToString(cipher.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void testEncryptUsesV2Gcm() {
        String content = "hello jarboot - 中文";
        String encrypted = AesUtils.encrypt(content, KEY);
        Assert.assertTrue(encrypted.startsWith("v2:"));
        // base64(iv(12) + ct(与明文等长) + tag(16))
        int plainLen = content.getBytes(StandardCharsets.UTF_8).length;
        Assert.assertEquals(12 + plainLen + 16, Base64.getDecoder().decode(encrypted.substring(3)).length);
        Assert.assertEquals(content, AesUtils.decrypt(encrypted, KEY));
    }

    @Test
    public void testEncryptUsesRandomIv() {
        String content = "same content";
        String first = AesUtils.encrypt(content, KEY);
        String second = AesUtils.encrypt(content, KEY);
        // 相同明文使用随机IV，密文不同
        Assert.assertNotEquals(first, second);
        Assert.assertEquals(content, AesUtils.decrypt(first, KEY));
        Assert.assertEquals(content, AesUtils.decrypt(second, KEY));
    }

    @Test
    public void testLegacyEcbCiphertextStillDecrypts() throws Exception {
        String content = "D:\\jarboot\\workspace\\demo";
        // 使用与旧版本完全相同的算法生成的密文
        String legacy = legacyEncrypt(content, KEY);
        Assert.assertFalse(legacy.startsWith("v2:"));
        Assert.assertEquals(content, AesUtils.decrypt(legacy, KEY));
    }

    @Test
    public void testLegacyDecryptBytesRemainsCompatible() throws Exception {
        String content = "legacy bytes";
        Cipher cipher = Cipher.getInstance(LEGACY_ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "AES"));
        byte[] legacyBytes = cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
        Assert.assertEquals(content, AesUtils.decrypt(AesUtils.base64Encode(legacyBytes), KEY));
    }

    @Test
    public void testTamperedCiphertextIsRejected() {
        String encrypted = AesUtils.encrypt("secret", KEY);
        byte[] bytes = Base64.getDecoder().decode(encrypted.substring(3));
        // 篡改密文的第一个字节（iv为前12字节）
        bytes[12] ^= 0x01;
        String tampered = "v2:" + Base64.getEncoder().encodeToString(bytes);
        try {
            AesUtils.decrypt(tampered, KEY);
            Assert.fail("GCM tag verification should fail");
        } catch (JarbootException e) {
            // expected: GCM认证失败（AEADBadTagException），JarbootException仅保留message
            Assert.assertTrue("GCM tag mismatch expected: " + e.getMessage(),
                    e.getMessage() != null && e.getMessage().toLowerCase(java.util.Locale.ROOT).contains("tag mismatch"));
        }
    }

    @Test
    public void testEmptyAndNull() {
        Assert.assertNull(AesUtils.decrypt(null, KEY));
        Assert.assertNull(AesUtils.decrypt("", KEY));
    }

    @Test
    public void testDefaultKeyRoundTrip() {
        // 使用与agent共享的密钥文件中的默认密钥
        String content = "default key";
        Assert.assertEquals(content, AesUtils.decrypt(AesUtils.encrypt(content)));
    }
}
