package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.JarbootException;
import org.apache.commons.io.FileUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES的加密和解密
 * <p>
 * 加密统一使用 AES/GCM/NoPadding（随机IV，带认证标签），密文格式为 "v2:" + base64(iv(12字节) + 密文 + tag(16字节))；
 * 解密兼容两种格式：带 "v2:" 前缀的按GCM解密，否则按历史版本 AES/ECB/PKCS5Padding 解密，
 * 以保证升级前已落盘的加密数据（如工作空间路径、文件路径等）仍可读取。
 * </p>
 * @author majianzheng
 */
@SuppressWarnings({"java:S5542"})
public class AesUtils {
    /** 密钥 (需要前端和后端保持一致) */
    private static final String KEY;
    /** 新版算法：GCM认证加密 */
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    /** 历史版本算法（ECB模式不安全，仅用于兼容解密旧数据，不再用于加密） */
    private static final String LEGACY_ALGORITHM = "AES/ECB/PKCS5Padding";
    /** 新版密文前缀 */
    private static final String V2_PREFIX = "v2:";
    /** GCM IV长度（字节） */
    private static final int GCM_IV_LENGTH = 12;
    /** GCM 认证标签长度（位） */
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    static {
        KEY = loadKey();
    }

    /**
     * 从 ${JARBOOT_HOME}/.cache/secretKey16 读取密钥（server与agent共享），不存在则随机生成并写入；
     * 未设置 JARBOOT_HOME（如单元测试环境）时退化为随机密钥，避免类初始化失败
     * @return 密钥
     */
    private static String loadKey() {
        File file;
        try {
            file = CacheDirHelper.getAesKeyFile();
        } catch (Exception e) {
            AnsiLog.error("获取AES密钥文件失败，使用随机密钥");
            AnsiLog.error(e);
            return StringUtils.randomString(16);
        }
        String temp = StringUtils.EMPTY;
        try {
            if (file.exists()) {
                temp = FileUtils.readFileToString(file, StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            // ignore
        }
        if (StringUtils.isEmpty(temp)) {
            temp = StringUtils.randomString(16);
            try {
                FileUtils.writeStringToFile(file, temp, StandardCharsets.UTF_8);
            } catch (Exception e) {
                // ignore
            }
        }
        return temp;
    }

    /**
     * AES解码
     * @param encrypt 内容
     * @return 解码内容
     */
    public static String decrypt(String encrypt) {
        try {
            return decrypt(encrypt, KEY);
        } catch (Exception e) {
            AnsiLog.error(e);
            throw new JarbootException(e);
        }
    }

    /**
     * AES加密
     * @param content 内容
     * @return 加密内容
     */
    public static String encrypt(String content) {
        try {
            return encrypt(content, KEY);
        } catch (Exception e) {
            AnsiLog.error(e);
            throw new JarbootException(e);
        }
    }

    /**
     * 将byte[]转为各种进制的字符串
     * @param bytes byte[]
     * @param radix 可以转换进制的范围，从Character.MIN_RADIX到Character.MAX_RADIX，超出范围后变为10进制
     * @return 转换后的字符串
     */
    public static String binary(byte[] bytes, int radix){
        return new BigInteger(1, bytes).toString(radix);
    }

    /**
     * base 64 encode
     * @param bytes 待编码的byte[]
     * @return 编码后的base 64 code
     */
    public static String base64Encode(byte[] bytes){
        return Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * base 64 decode
     * @param base64Code 待解码的base 64 code
     * @return 解码后的byte[]
     */
    public static byte[] base64Decode(String base64Code) {
        return StringUtils.isEmpty(base64Code) ? null : Base64.getDecoder().decode(base64Code);
    }


    /**
     * AES加密
     * @param content 待加密的内容
     * @param encryptKey 加密密钥
     * @return 加密后的byte[]（iv + 密文 + tag）
     */
    public static byte[] encryptToBytes(String content, String encryptKey) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(encryptKey.getBytes(StandardCharsets.UTF_8), "AES"),
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return out;
        } catch (Exception e) {
            throw new JarbootException(e);
        }
    }


    /**
     * AES加密为 "v2:" + base 64 code
     * @param content 待加密的内容
     * @param encryptKey 加密密钥
     * @return 加密后的 "v2:" + base 64 code
     */
    public static String encrypt(String content, String encryptKey) {
        return V2_PREFIX + base64Encode(encryptToBytes(content, encryptKey));
    }

    /**
     * AES解密（新版格式：iv + 密文 + tag）
     * @param encryptBytes 待解密的byte[]
     * @param decryptKey 解密密钥
     * @return 解密后的String
     */
    public static String decryptByBytes(byte[] encryptBytes, String decryptKey) {
        if (null == encryptBytes || encryptBytes.length < GCM_IV_LENGTH) {
            throw new JarbootException("Invalid ciphertext!");
        }
        try {
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(decryptKey.getBytes(StandardCharsets.UTF_8), "AES"),
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, encryptBytes, 0, GCM_IV_LENGTH));
            byte[] decryptBytes = cipher.doFinal(encryptBytes, GCM_IV_LENGTH, encryptBytes.length - GCM_IV_LENGTH);
            return new String(decryptBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new JarbootException(e);
        }
    }

    /**
     * 历史版本（AES/ECB/PKCS5Padding）密文解密，仅用于兼容升级前已落盘的数据
     * @param encryptBytes 待解密的byte[]
     * @param decryptKey 解密密钥
     * @return 解密后的String
     */
    private static String legacyDecryptByBytes(byte[] encryptBytes, String decryptKey) {
        try {
            Cipher cipher = Cipher.getInstance(LEGACY_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(decryptKey.getBytes(StandardCharsets.UTF_8), "AES"));
            byte[] decryptBytes = cipher.doFinal(encryptBytes);
            return new String(decryptBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new JarbootException(e);
        }
    }


    /**
     * 将base 64 code AES解密，兼容新版（"v2:"前缀，GCM）与历史版本（ECB）两种格式
     * @param encryptStr 待解密的base 64 code
     * @param decryptKey 解密密钥
     * @return 解密后的string
     */
    public static String decrypt(String encryptStr, String decryptKey) {
        if (StringUtils.isEmpty(encryptStr)) {
            return null;
        }
        final byte[] bytes;
        try {
            bytes = encryptStr.startsWith(V2_PREFIX)
                    ? base64Decode(encryptStr.substring(V2_PREFIX.length()))
                    : base64Decode(encryptStr);
        } catch (IllegalArgumentException e) {
            // 非 base64 的密文（被篡改或格式错误）统一按解密失败处理
            throw new JarbootException("Invalid ciphertext!");
        }
        return encryptStr.startsWith(V2_PREFIX)
                ? decryptByBytes(bytes, decryptKey)
                : legacyDecryptByBytes(bytes, decryptKey);
    }

    private AesUtils() {}
}
