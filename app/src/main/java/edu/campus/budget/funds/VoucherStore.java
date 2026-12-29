package edu.campus.budget.funds;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static edu.campus.budget.funds.FundsService.check;

@Component
class VoucherStore {
    record Stored(String key, String name, String mime, long size) {}
    private final Path root;

    VoucherStore(@Value("${funds.storage:${user.home}/.student-budget/vouchers}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
    }

    private String type(byte[] bytes, String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        String head = HexFormat.of().formatHex(bytes, 0, Math.min(bytes.length, 16));
        String tail = new String(bytes, Math.max(0,bytes.length-1024), Math.min(bytes.length,1024), StandardCharsets.ISO_8859_1);
        if (lower.endsWith(".pdf") && head.startsWith("255044462d") && tail.contains("%%EOF")) return "application/pdf";
        if (lower.endsWith(".png") && head.startsWith("89504e470d0a1a0a0000000d49484452") && tail.contains("IEND")) return "image/png";
        if ((lower.endsWith(".jpg") || lower.endsWith(".jpeg")) && head.startsWith("ffd8ff") && tail.endsWith("\u00ff\u00d9")) return "image/jpeg";
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请上传格式与扩展名一致的 PDF、JPEG 或 PNG 凭证");
    }

    Stored save(MultipartFile file) throws IOException {
        check(!file.isEmpty(), "凭证不能为空");
        String name = file.getOriginalFilename();
        check(name!=null && !name.isBlank() && name.length()<=255 && !name.contains("/") && !name.contains("\\")
            && name.chars().noneMatch(Character::isISOControl), "请检查凭证文件名");
        byte[] bytes = file.getBytes();
        String mime = type(bytes,name);
        Files.createDirectories(root);
        String key = UUID.randomUUID().toString();
        Path path = root.resolve(key);
        Files.createFile(path);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try { Files.deleteIfExists(path); }
                    catch (IOException e) { path.toFile().deleteOnExit(); }
                }
            }
        });
        Files.write(path,bytes);
        return new Stored(key,name,mime,bytes.length);
    }

    Path requireFile(String key) {
        Path path = root.resolve(key).normalize();
        if (!root.equals(path.getParent()) || !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "凭证文件不存在");
        return path;
    }

    ResponseEntity<FileSystemResource> download(String key, String name) {
        Path path = requireFile(key);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header("X-Content-Type-Options","nosniff")
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(name,StandardCharsets.UTF_8).build().toString())
            .cacheControl(CacheControl.noStore()).body(new FileSystemResource(path));
    }
}
