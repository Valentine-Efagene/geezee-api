package com.geezee.api.admin.media.web;

import com.geezee.api.admin.media.service.MediaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/media")
class MediaController {
    private final MediaService media;
    MediaController(MediaService media) { this.media = media; }

    @PostMapping("/upload-url")
    @ResponseStatus(HttpStatus.CREATED)
    UploadResponse upload(@Valid @RequestBody UploadRequest body) { return media.upload(body.filename(), body.contentType()); }
}
