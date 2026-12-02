package com.forgepilot.project.web;

import jakarta.validation.constraints.Size;

public record CloseRequirementRequest(@Size(max = 20000) String reason) {}
