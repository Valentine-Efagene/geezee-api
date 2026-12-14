package com.geezee.api.admin.media.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record UploadRequest(@Text @NotNull @Size(min = 1, max = 200) String filename,
        @Text @NotNull @Size(min = 1, max = 100) String contentType) {}
