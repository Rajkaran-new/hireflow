
package com.rajkaranyadav.job_service.service;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import com.rajkaranyadav.job_service.config.CacheConfig;
import com.rajkaranyadav.job_service.dtos.JobCreateDTO;
import com.rajkaranyadav.job_service.dtos.JobResponseDTO;
import com.rajkaranyadav.job_service.entities.Job;
import com.rajkaranyadav.job_service.entities.JobSkill;
import com.rajkaranyadav.job_service.entities.JobStatus;
import com.rajkaranyadav.job_service.entities.SavedJob;
import com.rajkaranyadav.job_service.exception.DuplicateResourceException;
import com.rajkaranyadav.job_service.exception.ResourceNotFoundException;
import com.rajkaranyadav.job_service.mapper.JobMapper;
import com.rajkaranyadav.job_service.repository.JobRepository;
import com.rajkaranyadav.job_service.repository.JobSkillRepository;
import com.rajkaranyadav.job_service.repository.SavedJobRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class JobServiceImpl implements IJobService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt", "title", "salaryMin", "salaryMax", "experienceRequired"
    );

    // Similar job recommendation configuration
    private static final int MAX_RECOMMENDATIONS = 20;
    private static final int CANDIDATE_POOL_SIZE = 200;
    private static final double MIN_SIMILARITY_SCORE = 30.0;

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final SavedJobRepository savedJobRepository;

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.JOBS_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_SEARCH, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_COMPANY, allEntries = true)
    })
    public JobResponseDTO createJob(JobCreateDTO dto, Long createdBy) {
        Job job = JobMapper.toEntity(dto);
        job.setCreatedBy(createdBy);
        job.setStatus(JobStatus.OPEN);
        Job saved = jobRepository.save(job);
        saveSkills(saved.getId(), dto.getSkills());
        return withSkills(JobMapper.toDTO(saved));
    }

    @Override
    @Cacheable(value = CacheConfig.JOBS_BY_ID, key = "#id")
    public JobResponseDTO getJobById(Long id) {
        return withSkills(JobMapper.toDTO(findById(id)));
    }

    @Override
    @Cacheable(value = CacheConfig.JOBS_LIST, key = "{#page, #size, #sortBy, #sortDir}")
    public Page<JobResponseDTO> getAllJobs(int page, int size, String sortBy, String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        return jobRepository.findAll(pageable)
                .map(job -> withSkills(JobMapper.toDTO(job)));
    }

    @Override
    @Cacheable(value = CacheConfig.JOBS_BY_COMPANY, key = "{#companyId, #page, #size, #sortBy, #sortDir}")
    public Page<JobResponseDTO> getJobsByCompany(Long companyId, int page, int size, String sortBy, String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        return jobRepository.findByCompanyId(companyId, pageable)
                .map(job -> withSkills(JobMapper.toDTO(job)));
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.JOBS_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_SEARCH, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_COMPANY, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_ID, key = "#id")
    })
    public JobResponseDTO updateJob(Long id, JobCreateDTO dto, Long requestingUserId) {
        Job job = findById(id);
        job.setTitle(dto.getTitle());
        job.setDescription(dto.getDescription());
        job.setLocation(dto.getLocation());
        job.setSalaryMin(dto.getMinSalary());
        job.setSalaryMax(dto.getMaxSalary());
        job.setJobType(dto.getJobType());
        job.setExperienceRequired(dto.getExperienceRequired());

        Job saved = jobRepository.save(job);

        if (dto.getSkills() != null) {
            jobSkillRepository.deleteByJobId(saved.getId());
            saveSkills(saved.getId(), dto.getSkills());
        }

        return withSkills(JobMapper.toDTO(saved));
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.JOBS_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_SEARCH, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_COMPANY, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_ID, key = "#id")
    })
    public JobResponseDTO updateJobStatus(Long id, JobStatus status, Long requestingUserId) {
        Job job = findById(id);
        job.setStatus(status);
        return withSkills(JobMapper.toDTO(jobRepository.save(job)));
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.JOBS_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_SEARCH, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_COMPANY, allEntries = true),
            @CacheEvict(value = CacheConfig.JOBS_BY_ID, key = "#id")
    })
    public void deleteJob(Long id, Long requestingUserId) {
        Job job = findById(id);
        jobSkillRepository.deleteByJobId(id);
        jobRepository.delete(job);
    }

    @Override
    @Cacheable(value = CacheConfig.JOBS_SEARCH,
            key = "{#keyword, #location, #jobType, #minSalary, #maxExperience, #page, #size, #sortBy, #sortDir}")
    public Page<JobResponseDTO> searchJobs(
            String keyword,
            String location,
            String jobType,
            Double minSalary,
            Integer maxExperience,
            int page,
            int size,
            String sortBy,
            String sortDir) {

        Pageable pageable = buildPageable(page, size, sortBy, sortDir);

        return jobRepository.searchJobs(
                        JobStatus.OPEN,
                        keyword,
                        location,
                        jobType,
                        minSalary,
                        maxExperience,
                        pageable)
                .map(job -> withSkills(JobMapper.toDTO(job)));
    }

    @Override
    public void saveJob(Long userId, Long jobId) {
        findById(jobId);

        if (savedJobRepository.existsByUserIdAndJobId(userId, jobId)) {
            throw new DuplicateResourceException("Job already saved: " + jobId);
        }

        savedJobRepository.save(
                SavedJob.builder()
                        .userId(userId)
                        .jobId(jobId)
                        .build()
        );
    }

    @Override
    public void unsaveJob(Long userId, Long jobId) {
        SavedJob savedJob = savedJobRepository.findByUserIdAndJobId(userId, jobId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Saved job not found: " + jobId));

        savedJobRepository.delete(savedJob);
    }

    @Override
    public Page<JobResponseDTO> getSavedJobs(Long userId, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.max(size, 1),
                Sort.by(Sort.Direction.DESC, "savedAt")
        );

        return savedJobRepository.findByUserId(userId, pageable)
                .map(savedJob ->
                        withSkills(JobMapper.toDTO(findById(savedJob.getJobId()))));
    }

    @Override
    public List<Long> getSavedJobIds(Long userId) {
        return savedJobRepository.findByUserId(userId)
                .stream()
                .map(SavedJob::getJobId)
                .toList();
    }

    // Similar job recommendation feature

    @Override
    public List<JobResponseDTO> getSimilarJobs(Long jobId, int limit) {

        Job originalJob = findById(jobId);

        int safeLimit = Math.max(
                1, Math.min(limit, MAX_RECOMMENDATIONS));

        // Retrieve recent open jobs, excluding the original job
        List<Job> candidates = jobRepository.findRecommendationCandidates(
                jobId,
                JobStatus.OPEN,
                PageRequest.of(0, CANDIDATE_POOL_SIZE)
        );

        if (candidates.isEmpty()) {
            return List.of();
        }

        // Collect original and candidate job IDs
        List<Long> jobIds = new ArrayList<>();
        jobIds.add(jobId);

        candidates.forEach(job -> jobIds.add(job.getId()));

        // Fetch all required skills in a single database query
        Map<Long, List<String>> skillsByJob =
                jobSkillRepository.findByJobIdIn(jobIds)
                        .stream()
                        .collect(Collectors.groupingBy(
                                JobSkill::getJobId,
                                Collectors.mapping(
                                        JobSkill::getSkillName,
                                        Collectors.toList()
                                )
                        ));

        List<String> originalSkills =
                skillsByJob.getOrDefault(jobId, List.of());

        // Calculate similarity, filter and rank recommendations
        return candidates.stream()
                .map(candidate -> new ScoredJob(
                        candidate,
                        calculateSimilarity(
                                originalJob,
                                candidate,
                                originalSkills,
                                skillsByJob.getOrDefault(
                                        candidate.getId(), List.of())
                        )
                ))
                .filter(result -> result.score() >= MIN_SIMILARITY_SCORE)
                .sorted(Comparator.comparingDouble(ScoredJob::score)
                        .reversed()
                        .thenComparing(result -> result.job().getId()))
                .limit(safeLimit)
                .map(result -> {
                    JobResponseDTO dto = JobMapper.toDTO(result.job());

                    dto.setSkills(skillsByJob.getOrDefault(
                            result.job().getId(), List.of()));

                    return dto;
                })
                .toList();
    }

    // Calculate weighted similarity score out of 100
    private double calculateSimilarity(
        Job original,
        Job candidate,
        List<String> originalSkills,
        List<String> candidateSkills) {

    double skillOverlap = calculateOverlap(
            normalizeSkills(originalSkills),
            normalizeSkills(candidateSkills));

    double titleOverlap = calculateOverlap(
            tokenizeTitle(original.getTitle()),
            tokenizeTitle(candidate.getTitle()));

    // Reject jobs with no matching skills or title words.
    if (skillOverlap == 0 && titleOverlap == 0) {
        return 0;
    }

    double score = 0;

    score += 40 * skillOverlap;
    score += 25 * titleOverlap;

    if (matches(original.getJobType(), candidate.getJobType())) {
        score += 15;
    }

    if (matches(original.getLocation(), candidate.getLocation())) {
        score += 10;
    }

    long difference = Math.abs(
            (long) original.getExperienceRequired()
            - candidate.getExperienceRequired());

    if (difference == 0) {
        score += 10;
    } else if (difference == 1) {
        score += 7;
    } else if (difference == 2) {
        score += 4;
    }

    return score;
}

private Set<String> normalizeSkills(List<String> skills) {
    return skills.stream()
            .filter(skill -> skill != null && !skill.isBlank())
            .map(skill -> skill.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
}

private Set<String> tokenizeTitle(String title) {
    Set<String> words = new HashSet<>();

    if (title == null || title.isBlank()) {
        return words;
    }

    for (String word : title.toLowerCase(Locale.ROOT)
            .split("[^\\p{L}\\p{N}+#]+")) {

        if (!word.isBlank()) {
            words.add(word);
        }
    }

    return words;
}

    // Jaccard similarity: intersection divided by union
    private double calculateOverlap(
            Set<String> first,
            Set<String> second) {

        if (first.isEmpty() || second.isEmpty()) {
            return 0;
        }

        Set<String> intersection = new HashSet<>(first);
        intersection.retainAll(second);

        Set<String> union = new HashSet<>(first);
        union.addAll(second);

        return (double) intersection.size() / union.size();
    }

    // Null-safe and case-insensitive string comparison
    private boolean matches(String first, String second) {
        return first != null
                && second != null
                && !first.isBlank()
                && !second.isBlank()
                && first.trim().equalsIgnoreCase(second.trim());
    }

    // Internal representation of a ranked job
    private record ScoredJob(Job job, double score) {
    }

    // Existing helper methods

    private Pageable buildPageable(int page, int size, String sortBy, String sortDir) {
        String normalizedSortBy = ALLOWED_SORT_FIELDS.contains(sortBy)
                ? sortBy : "createdAt";

        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir)
                ? Sort.Direction.ASC : Sort.Direction.DESC;

        return PageRequest.of(
                Math.max(page, 0),
                Math.max(size, 1),
                Sort.by(direction, normalizedSortBy)
        );
    }

    private Job findById(Long id) {
        return jobRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Job not found with id: " + id));
    }

    private void saveSkills(Long jobId, List<String> skills) {
        if (skills == null || skills.isEmpty()) return;

        for (String skillName : skills) {
            if (skillName != null && !skillName.isBlank()) {
                jobSkillRepository.save(
                        JobSkill.builder()
                                .jobId(jobId)
                                .skillName(skillName.trim())
                                .build()
                );
            }
        }
    }

    private JobResponseDTO withSkills(JobResponseDTO dto) {
        List<String> skills = jobSkillRepository.findByJobId(dto.getId())
                .stream()
                .map(JobSkill::getSkillName)
                .toList();

        dto.setSkills(skills);
        return dto;
    }
}
