package com.geezee.api.admin.media.service;

import com.geezee.api.admin.media.web.UploadResponse;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Service
public class MediaService {
    private static final Map<String,String> TYPES = Map.of("image/jpeg",".jpg","image/png",".png","image/webp",".webp",
            "video/mp4",".mp4","video/webm",".webm");
    private final GeezeeProperties config;
    private S3Presigner presigner;
    public MediaService(GeezeeProperties config) { this.config = config; }


    public UploadResponse upload(String name, String type) { return sign("products/" + config.stage() + "/", name, type, null); }

    /** For a customer's photo. The size is part of the signature, so storage refuses anything bigger. */
    public UploadResponse uploadPhoto(String folder, String type, long bytes) {
        if (type == null || !type.startsWith("image/")) throw new BadRequestException("Photos must be JPG, PNG or WebP");
        return sign(folder, "photo", type, bytes);
    }

    /** The address a file in {@code folder} is served from. */
    public String publicUrl(String folder) { return config.media().cdnBaseUrl().trim().replaceFirst("/$", "") + "/" + folder; }

    private UploadResponse sign(String folder, String name, String type, Long bytes) {
        String extension = TYPES.get(type);
        if (extension == null) throw new BadRequestException("Invalid contentType");
        var bucket = config.media().bucket().trim();
        var cdn = config.media().cdnBaseUrl().trim();
        if (bucket.isEmpty() || cdn.isEmpty())
            throw new ApiStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Media storage is not configured (MEDIA_BUCKET / MEDIA_CDN_BASE_URL)");
        var file = name.substring(name.lastIndexOf('/') + 1);
        int dot = file.lastIndexOf('.');
        if (dot > 0 && !file.equals("..") && !extension.equals(file.substring(dot).toLowerCase(Locale.ROOT)))
            throw new BadRequestException("Filename extension does not match content type");
        String key = folder + UUID.randomUUID() + extension;
        // The dashboard sends only Content-Type. Signing any additional header would
        // make its PUT fail even though the presigned URL itself is valid.
        var url = presigner().presignPutObject(request -> request.signatureDuration(Duration.ofSeconds(600))
                .putObjectRequest(put -> put.bucket(bucket).key(key).contentType(type).contentLength(bytes)));
        return new UploadResponse(url.url().toString(), key, publicUrl(key), 600);
    }

    private synchronized S3Presigner presigner() {
        if (presigner == null) presigner = S3Presigner.builder().region(Region.of(config.awsRegion())).build();
        return presigner;
    }
    @PreDestroy synchronized void close() { if (presigner != null) presigner.close(); }
}
