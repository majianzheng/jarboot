package io.github.majianzheng.jarboot.common.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 路径安全校验工具。
 * <p>
 * 所有来自前端/接口参数的路径、文件名，拼进服务端文件路径之前都必须经过这里：
 * <ul>
 *     <li>{@link #resolveInside(Path, String)}：把用户给的相对路径解析到某个基础目录内，越界（..、绝对路径、符号链接逃逸）直接拒绝；</li>
 *     <li>{@link #checkFileName(String)}：只允许一个单纯的文件/目录名，不允许任何分隔符和 .. ；</li>
 *     <li>{@link #checkRelativePath(String)}：只允许相对路径，不允许以 / 或盘符开头，不允许 .. 段。</li>
 * </ul>
 * 校验失败统一抛 {@link IllegalArgumentException}，调用方按参数错误处理。
 *
 * @author majianzheng
 */
public final class PathGuard {

    /** Windows 文件名里不允许出现的字符（不含 / 和 \，这两个在所有平台都拒绝） */
    private static final String WINDOWS_INVALID = "<>:\"|?*";

    private PathGuard() {
    }

    /**
     * 把用户传入的路径解析到 {@code baseDir} 之内。
     * <p>
     * 分隔符 / 与 \ 均按目录分隔符处理：前端可能来自 Windows 浏览器而服务端跑在 Linux 上，
     * 若把 \ 当普通字符，{@code ..\x} 在 Linux 上会被当成一个落在目录内的文件名而绕过越界检查。
     *
     * @param baseDir   基础目录（服务端自己决定的，不是用户输入）
     * @param untrusted 用户输入的路径，可以是相对路径，也可以是 baseDir 之下的绝对路径
     * @return 规范化后的绝对路径，保证位于 baseDir 之内
     * @throws IllegalArgumentException 路径为空、格式非法、或解析后落在 baseDir 之外
     */
    public static Path resolveInside(Path baseDir, String untrusted) {
        if (untrusted == null || untrusted.trim().isEmpty()) {
            throw new IllegalArgumentException("path must not be empty");
        }
        final Path root = normalize(baseDir);
        final Path candidate;
        try {
            final Path given = Paths.get(toPlatformPath(untrusted.trim()));
            candidate = normalize(given.isAbsolute() ? given : root.resolve(given));
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("invalid path: " + untrusted, e);
        }
        if (!isInside(root, candidate)) {
            throw new IllegalArgumentException("path escapes base directory: " + untrusted);
        }
        return candidate;
    }

    public static Path resolveInside(String baseDir, String untrusted) {
        return resolveInside(Paths.get(baseDir), untrusted);
    }

    /**
     * 判断 {@code candidate} 是否位于 {@code baseDir} 之内（两者都会先做绝对路径 + normalize 处理）。
     */
    public static boolean isInside(Path baseDir, Path candidate) {
        final Path root = normalize(baseDir);
        final Path target = normalize(candidate);
        // 字面上在目录内时，真实路径无法确定（如目录尚不存在）才按字面结果放行；
        // 能取到真实路径时必须再比一次，防止中间的符号链接/junction 指向目录之外
        return isRealInside(root, target, target.startsWith(root));
    }

    private static boolean isRealInside(Path root, Path target, boolean lexicalResult) {
        try {
            final Path realRoot = root.toRealPath();
            // 父目录可能不存在，向上找到第一个存在的目录取真实路径
            Path existing = target;
            int missing = 0;
            while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
                existing = existing.getParent();
                missing++;
            }
            if (existing == null) {
                return lexicalResult;
            }
            Path real = existing.toRealPath();
            for (int i = 0; i < missing; i++) {
                real = real.resolve(target.getName(target.getNameCount() - missing + i));
            }
            return real.startsWith(realRoot);
        } catch (IOException e) {
            return lexicalResult;
        }
    }

    /**
     * 只允许一个单纯的文件/目录名：不能为空，不能含 / 或 \ ，不能是 . 或 .. ，不能含路径分隔符或 NUL。
     */
    public static String checkFileName(String name) {
        if (name == null) {
            throw new IllegalArgumentException("file name must not be null");
        }
        final String n = name.trim();
        if (n.isEmpty() || ".".equals(n) || "..".equals(n)) {
            throw new IllegalArgumentException("invalid file name: " + name);
        }
        if (n.length() > 255) {
            throw new IllegalArgumentException("file name too long: " + name);
        }
        if (n.indexOf('/') >= 0 || n.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("invalid file name: " + name);
        }
        if (OSUtils.isWindows()) {
            for (int i = 0; i < n.length(); i++) {
                char c = n.charAt(i);
                //换行、制表符等控制字符在 Linux 上是合法文件名字符，这里统一拒绝
                if (Character.isISOControl(c) || WINDOWS_INVALID.indexOf(c) >= 0) {
                    throw new IllegalArgumentException("invalid file name: " + name);
                }
            }
        } else {
            for (int i = 0; i < n.length(); i++) {
                if (Character.isISOControl(n.charAt(i))) {
                    throw new IllegalArgumentException("invalid file name: " + name);
                }
            }
        }
        return n;
    }

    /**
     * 只允许相对路径：不能为空，不能以 / 或 \ 开头，不能带盘符，不能含有 .. 段。
     */
    public static String checkRelativePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            throw new IllegalArgumentException("path must not be empty");
        }
        final String p = path.trim();
        if (p.startsWith("/") || p.startsWith("\\") || p.matches("^[A-Za-z]:.*")) {
            throw new IllegalArgumentException("absolute path not allowed: " + path);
        }
        for (String seg : p.replace('\\', '/').split("/")) {
            if ("..".equals(seg)) {
                throw new IllegalArgumentException("'..' not allowed: " + path);
            }
        }
        return p;
    }

    private static Path normalize(Path p) {
        return p.toAbsolutePath().normalize();
    }

    /**
     * 把用户输入里的 \ 统一换成 /。Windows 的 java.io 也接受 /，所以各平台可以无差别地先做这一步。
     */
    private static String toPlatformPath(String p) {
        return p.indexOf('\\') >= 0 ? p.replace('\\', '/') : p;
    }
}
