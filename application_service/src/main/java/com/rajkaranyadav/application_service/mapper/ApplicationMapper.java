package com.rajkaranyadav.application_service.mapper;

import com.rajkaranyadav.application_service.dtos.ApplicationCreateDTO;
import com.rajkaranyadav.application_service.dtos.ApplicationResponseDTO;
import com.rajkaranyadav.application_service.entities.Application;

public class ApplicationMapper {

    public static ApplicationResponseDTO toDTO(Application application) {

        ApplicationResponseDTO dto = new ApplicationResponseDTO();

        dto.setId(application.getId());
        dto.setJobId(application.getJobId());
        dto.setUserId(application.getUserId());
        dto.setStatus(application.getStatus().name());
        dto.setAppliedAt(application.getAppliedAt());
        dto.setUpdatedAt(application.getUpdatedAt());
        dto.setResumeUrl(application.getResumeUrl());

        return dto;
    }

    public static Application toEntity(ApplicationCreateDTO dto) {

        Application application = new Application();

        application.setJobId(dto.getJobId());
        application.setUserId(dto.getUserId());

        return application;
    }

}