package com.geezee.api.admin.media.web;

public record UploadResponse(String uploadUrl, String key, String publicUrl, int expiresIn) {}
