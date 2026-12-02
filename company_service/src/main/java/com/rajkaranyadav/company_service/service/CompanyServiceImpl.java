package com.rajkaranyadav.company_service.service;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import com.rajkaranyadav.company_service.config.CacheConfig;
import com.rajkaranyadav.company_service.dtos.CompanyCreateDTO;
import com.rajkaranyadav.company_service.dtos.CompanyResponseDTO;
import com.rajkaranyadav.company_service.dtos.RecruiterDTO;
import com.rajkaranyadav.company_service.entities.Company;
import com.rajkaranyadav.company_service.entities.Recruiter;
import com.rajkaranyadav.company_service.exception.DuplicateResourceException;
import com.rajkaranyadav.company_service.exception.ResourceNotFoundException;
import com.rajkaranyadav.company_service.mapper.CompanyMapper;
import com.rajkaranyadav.company_service.mapper.RecruiterMapper;
import com.rajkaranyadav.company_service.repository.CompanyRepository;
import com.rajkaranyadav.company_service.repository.RecruiterRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class CompanyServiceImpl implements ICompanyService {

    private final CompanyRepository companyRepository;
    private final RecruiterRepository recruiterRepository;

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.COMPANIES_LIST, allEntries = true)
    })
    public CompanyResponseDTO createCompany(CompanyCreateDTO dto) {
        if (companyRepository.existsByName(dto.getName())) {
            throw new DuplicateResourceException("Company already exists: " + dto.getName());
        }
        Company company = CompanyMapper.toEntity(dto);
        return CompanyMapper.toDTO(companyRepository.save(company));
    }

    @Override
    @Cacheable(value = CacheConfig.COMPANIES_BY_ID, key = "#id")
    public CompanyResponseDTO getCompanyById(Long id) {
        return CompanyMapper.toDTO(findById(id));
    }

    @Override
    @Cacheable(value = CacheConfig.COMPANIES_LIST)
    public List<CompanyResponseDTO> getAllCompanies() {
        return companyRepository.findAll().stream().map(CompanyMapper::toDTO).toList();
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.COMPANIES_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.COMPANIES_BY_ID, key = "#id")
    })
    public CompanyResponseDTO updateCompany(Long id, CompanyCreateDTO dto) {
        Company company = findById(id);
        company.setName(dto.getName());
        company.setDescription(dto.getDescription());
        company.setWebsite(dto.getWebsite());
        company.setLocation(dto.getLocation());
        return CompanyMapper.toDTO(companyRepository.save(company));
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.COMPANIES_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.COMPANIES_BY_ID, key = "#id")
    })
    public void deleteCompany(Long id) {
        Company company = findById(id);
        companyRepository.delete(company);
    }

    @Override
    @CacheEvict(value = CacheConfig.COMPANY_RECRUITERS, key = "#companyId")
    public RecruiterDTO addRecruiter(Long companyId, RecruiterDTO dto) {
        findById(companyId); // ensure company exists
        if (recruiterRepository.existsByUserIdAndCompanyId(dto.getUserId(), companyId)) {
            throw new DuplicateResourceException("User is already a recruiter for this company");
        }
        Recruiter recruiter = RecruiterMapper.toEntity(dto);
        recruiter.setCompanyId(companyId);
        return RecruiterMapper.toDTO(recruiterRepository.save(recruiter));
    }

    @Override
    @Cacheable(value = CacheConfig.COMPANY_RECRUITERS, key = "#companyId")
    public List<RecruiterDTO> getRecruiters(Long companyId) {
        findById(companyId); // ensure company exists
        return recruiterRepository.findByCompanyId(companyId).stream()
                .map(RecruiterMapper::toDTO).toList();
    }

    @Override
    @CacheEvict(value = CacheConfig.COMPANY_RECRUITERS, key = "#companyId")
    public void removeRecruiter(Long companyId, Long recruiterId) {
        Recruiter recruiter = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found: " + recruiterId));
        if (!recruiter.getCompanyId().equals(companyId)) {
            throw new ResourceNotFoundException("Recruiter does not belong to this company");
        }
        recruiterRepository.delete(recruiter);
    }

    private Company findById(Long id) {
        return companyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found: " + id));
    }
}
