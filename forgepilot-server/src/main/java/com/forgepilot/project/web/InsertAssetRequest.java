package com.forgepilot.project.web;

import jakarta.validation.constraints.NotBlank;

public record InsertAssetRequest(@NotBlank String assetId) {}
