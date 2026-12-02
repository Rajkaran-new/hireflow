package com.rajkaranyadav.company_service.mapper;

import com.rajkaranyadav.company_service.dtos.CompanyCreateDTO;
import com.rajkaranyadav.company_service.dtos.CompanyResponseDTO;
import com.rajkaranyadav.company_service.entities.Company;

public class CompanyMapper {

    public static CompanyResponseDTO toDTO(Company company) {

        CompanyResponseDTO dto = new CompanyResponseDTO();

        dto.setId(company.getId());
        dto.setName(company.getName());
        dto.setDescription(company.getDescription());
        dto.setWebsite(company.getWebsite());
        dto.setLocation(company.getLocation());

        return dto;
    }

    public static Company toEntity(CompanyCreateDTO dto) {

        Company company = new Company();

        company.setName(dto.getName());
        company.setDescription(dto.getDescription());
        company.setWebsite(dto.getWebsite());
        company.setLocation(dto.getLocation());

        return company;
    }

}