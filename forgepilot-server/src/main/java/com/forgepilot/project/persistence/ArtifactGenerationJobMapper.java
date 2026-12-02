package com.forgepilot.project.persistence;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.forgepilot.project.domain.ArtifactGenerationJob;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ArtifactGenerationJobMapper extends BaseMapper<ArtifactGenerationJob> {}
