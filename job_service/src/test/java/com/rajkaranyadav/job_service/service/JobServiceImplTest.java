package com.rajkaranyadav.job_service.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.rajkaranyadav.job_service.dtos.JobCreateDTO;
import com.rajkaranyadav.job_service.dtos.JobResponseDTO;
import com.rajkaranyadav.job_service.entities.Job;
import com.rajkaranyadav.job_service.entities.JobSkill;
import com.rajkaranyadav.job_service.entities.JobStatus;
import com.rajkaranyadav.job_service.entities.SavedJob;
import com.rajkaranyadav.job_service.exception.DuplicateResourceException;
import com.rajkaranyadav.job_service.exception.ResourceNotFoundException;
import com.rajkaranyadav.job_service.repository.JobRepository;
import com.rajkaranyadav.job_service.repository.JobSkillRepository;
import com.rajkaranyadav.job_service.repository.SavedJobRepository;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceImplTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private JobSkillRepository jobSkillRepository;

    @Mock
    private SavedJobRepository savedJobRepository;

    @Captor
    private ArgumentCaptor<Pageable> pageableCaptor;

    private JobServiceImpl jobService;

    @BeforeEach
    void setUp() {
        jobService = new JobServiceImpl(jobRepository, jobSkillRepository, savedJobRepository);
        lenient().when(jobSkillRepository.findByJobId(anyLong())).thenReturn(List.of());
    }

    private JobCreateDTO sampleCreateDTO() {
        JobCreateDTO dto = new JobCreateDTO();
        dto.setTitle("Senior Backend Engineer");
        dto.setDescription("5+ years Java, Spring Boot");
        dto.setCompanyId(1L);
        dto.setLocation("Bangalore, India");
        dto.setMinSalary(120000);
        dto.setMaxSalary(180000);
        dto.setJobType("FULL_TIME");
        dto.setExperienceRequired(5);
        dto.setSkills(List.of("Java", "Spring Boot", "Kafka"));
        return dto;
    }

    private Job savedJob() {
        return Job.builder()
                .id(5L)
                .title("Senior Backend Engineer")
                .description("5+ years Java, Spring Boot")
                .companyId(1L)
                .location("Bangalore, India")
                .salaryMin(120000)
                .salaryMax(180000)
                .jobType("FULL_TIME")
                .experienceRequired(5)
                .status(JobStatus.OPEN)
                .createdBy(9L)
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    void createJob_setsStatusOpenAndCreatedBy_persistsSkills() {
        when(jobRepository.save(any(Job.class))).thenReturn(savedJob());

        JobResponseDTO result = jobService.createJob(sampleCreateDTO(), 9L);

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository).save(jobCaptor.capture());
        Job persisted = jobCaptor.getValue();
        assertThat(persisted.getStatus()).isEqualTo(JobStatus.OPEN);
        assertThat(persisted.getCreatedBy()).isEqualTo(9L);

        verify(jobSkillRepository, times(3)).save(any(JobSkill.class));
        assertThat(result.getId()).isEqualTo(5L);
        assertThat(result.getStatus()).isEqualTo("OPEN");
    }

    @Test
    void createJob_withNoSkills_doesNotTouchSkillRepository() {
        JobCreateDTO dto = sampleCreateDTO();
        dto.setSkills(null);
        when(jobRepository.save(any(Job.class))).thenReturn(savedJob());

        jobService.createJob(dto, 9L);

        verify(jobSkillRepository, never()).save(any(JobSkill.class));
    }

    @Test
    void createJob_skipsBlankSkillNames() {
        JobCreateDTO dto = sampleCreateDTO();
        dto.setSkills(List.of("Java", "  ", "", "Kafka"));
        when(jobRepository.save(any(Job.class))).thenReturn(savedJob());

        jobService.createJob(dto, 9L);

        verify(jobSkillRepository, times(2)).save(any(JobSkill.class));
    }

    @Test
    void getJobById_notFound_throwsResourceNotFoundException() {
        when(jobRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.getJobById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void getJobById_found_attachesSkills() {
        when(jobRepository.findById(5L)).thenReturn(Optional.of(savedJob()));
        when(jobSkillRepository.findByJobId(5L)).thenReturn(List.of(
                JobSkill.builder().id(1L).jobId(5L).skillName("Java").build(),
                JobSkill.builder().id(2L).jobId(5L).skillName("Kafka").build()
        ));

        JobResponseDTO result = jobService.getJobById(5L);

        assertThat(result.getSkills()).containsExactly("Java", "Kafka");
    }

    @Test
    void getAllJobs_appliesDefaultSortAndDirection() {
        when(jobRepository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(savedJob())));

        jobService.getAllJobs(0, 20, "createdAt", "desc");

        verify(jobRepository).findAll(pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertThat(pageable.getPageNumber()).isEqualTo(0);
        assertThat(pageable.getPageSize()).isEqualTo(20);
        Sort.Order order = pageable.getSort().getOrderFor("createdAt");
        assertThat(order).isNotNull();
        assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void getAllJobs_withUnknownSortField_fallsBackToCreatedAt() {
        when(jobRepository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        jobService.getAllJobs(0, 20, "salary; DROP TABLE jobs", "asc");

        verify(jobRepository).findAll(pageableCaptor.capture());
        Sort.Order order = pageableCaptor.getValue().getSort().getOrderFor("createdAt");
        assertThat(order).isNotNull();
        assertThat(order.getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void getAllJobs_withNegativePageAndSize_clampsToValidValues() {
        when(jobRepository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        jobService.getAllJobs(-5, -10, "createdAt", "desc");

        verify(jobRepository).findAll(pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertThat(pageable.getPageNumber()).isEqualTo(0);
        assertThat(pageable.getPageSize()).isEqualTo(1);
    }

    @Test
    void searchJobs_passesAllFiltersAndOnlySearchesOpenJobs() {
        Page<Job> page = new PageImpl<>(List.of(savedJob()));
        when(jobRepository.searchJobs(eq(JobStatus.OPEN), eq("Java"), eq("Bangalore"), eq("FULL_TIME"),
                eq(100000.0), eq(5), any(Pageable.class))).thenReturn(page);

        Page<JobResponseDTO> result = jobService.searchJobs(
                "Java", "Bangalore", "FULL_TIME", 100000.0, 5, 0, 20, "createdAt", "desc");

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(jobRepository).searchJobs(eq(JobStatus.OPEN), eq("Java"), eq("Bangalore"), eq("FULL_TIME"),
                eq(100000.0), eq(5), any(Pageable.class));
    }

    @Test
    void updateJob_whenSkillsProvided_replacesExistingSkills() {
        Job existing = savedJob();
        when(jobRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(jobRepository.save(any(Job.class))).thenReturn(existing);

        JobCreateDTO dto = sampleCreateDTO();
        dto.setSkills(List.of("Python"));
        jobService.updateJob(5L, dto, 9L);

        verify(jobSkillRepository).deleteByJobId(5L);
        verify(jobSkillRepository, times(1)).save(any(JobSkill.class));
    }

    @Test
    void updateJob_whenSkillsNull_doesNotTouchExistingSkills() {
        Job existing = savedJob();
        when(jobRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(jobRepository.save(any(Job.class))).thenReturn(existing);

        JobCreateDTO dto = sampleCreateDTO();
        dto.setSkills(null);
        jobService.updateJob(5L, dto, 9L);

        verify(jobSkillRepository, never()).deleteByJobId(anyLong());
        verify(jobSkillRepository, never()).save(any(JobSkill.class));
    }

    @Test
    void updateJobStatus_persistsNewStatus() {
        Job existing = savedJob();
        when(jobRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        JobResponseDTO result = jobService.updateJobStatus(5L, JobStatus.CLOSED, 9L);

        assertThat(result.getStatus()).isEqualTo("CLOSED");
        assertThat(existing.getStatus()).isEqualTo(JobStatus.CLOSED);
    }

    @Test
    void deleteJob_removesSkillsBeforeDeletingJob() {
        Job existing = savedJob();
        when(jobRepository.findById(5L)).thenReturn(Optional.of(existing));

        jobService.deleteJob(5L, 9L);

        var inOrder = inOrder(jobSkillRepository, jobRepository);
        inOrder.verify(jobSkillRepository).deleteByJobId(5L);
        inOrder.verify(jobRepository).delete(existing);
    }

    @Test
    void deleteJob_notFound_throwsAndNeverDeletesSkills() {
        when(jobRepository.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.deleteJob(42L, 9L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(jobSkillRepository, never()).deleteByJobId(anyLong());
    }

    @Test
    void saveJob_whenJobExistsAndNotAlreadySaved_persistsSavedJob() {
        when(jobRepository.findById(5L)).thenReturn(Optional.of(savedJob()));
        when(savedJobRepository.existsByUserIdAndJobId(9L, 5L)).thenReturn(false);

        jobService.saveJob(9L, 5L);

        ArgumentCaptor<SavedJob> captor = ArgumentCaptor.forClass(SavedJob.class);
        verify(savedJobRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(9L);
        assertThat(captor.getValue().getJobId()).isEqualTo(5L);
    }

    @Test
    void saveJob_whenJobDoesNotExist_throwsResourceNotFoundException() {
        when(jobRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.saveJob(9L, 99L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(savedJobRepository, never()).save(any(SavedJob.class));
    }

    @Test
    void saveJob_whenAlreadySaved_throwsDuplicateResourceException() {
        when(jobRepository.findById(5L)).thenReturn(Optional.of(savedJob()));
        when(savedJobRepository.existsByUserIdAndJobId(9L, 5L)).thenReturn(true);

        assertThatThrownBy(() -> jobService.saveJob(9L, 5L))
                .isInstanceOf(DuplicateResourceException.class);

        verify(savedJobRepository, never()).save(any(SavedJob.class));
    }

    @Test
    void unsaveJob_whenSaved_deletesSavedJob() {
        SavedJob existing = SavedJob.builder().id(1L).userId(9L).jobId(5L).build();
        when(savedJobRepository.findByUserIdAndJobId(9L, 5L)).thenReturn(Optional.of(existing));

        jobService.unsaveJob(9L, 5L);

        verify(savedJobRepository).delete(existing);
    }

    @Test
    void unsaveJob_whenNotSaved_throwsResourceNotFoundException() {
        when(savedJobRepository.findByUserIdAndJobId(9L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.unsaveJob(9L, 5L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(savedJobRepository, never()).delete(any(SavedJob.class));
    }

    @Test
    void getSavedJobs_returnsJobsForUsersSavedEntries() {
        SavedJob entry = SavedJob.builder().id(1L).userId(9L).jobId(5L).build();
        when(savedJobRepository.findByUserId(eq(9L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entry)));
        when(jobRepository.findById(5L)).thenReturn(Optional.of(savedJob()));

        Page<JobResponseDTO> result = jobService.getSavedJobs(9L, 0, 20);

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent().get(0).getId()).isEqualTo(5L);
    }

    @Test
    void getSavedJobIds_returnsJobIdsForUser() {
        when(savedJobRepository.findByUserId(9L)).thenReturn(List.of(
                SavedJob.builder().id(1L).userId(9L).jobId(5L).build(),
                SavedJob.builder().id(2L).userId(9L).jobId(7L).build()
        ));

        List<Long> result = jobService.getSavedJobIds(9L);

        assertThat(result).containsExactly(5L, 7L);
    }

    @Test
    void getSimilarJobs_ranksJobsBySimilarity() {

    Job original = savedJob();

    Job highlySimilar = savedJob();
    highlySimilar.setId(6L);

    Job partiallySimilar = savedJob();
    partiallySimilar.setId(7L);
    partiallySimilar.setTitle("Java Developer");

    when(jobRepository.findById(5L))
            .thenReturn(Optional.of(original));

    when(jobRepository.findRecommendationCandidates(
            eq(5L), eq(JobStatus.OPEN), any(Pageable.class)))
            .thenReturn(List.of(partiallySimilar, highlySimilar));

    when(jobSkillRepository.findByJobIdIn(anyList()))
            .thenReturn(List.of(
                    JobSkill.builder()
                            .jobId(5L).skillName("Java").build(),
                    JobSkill.builder()
                            .jobId(5L).skillName("Spring Boot").build(),
                    JobSkill.builder()
                            .jobId(6L).skillName("Java").build(),
                    JobSkill.builder()
                            .jobId(6L).skillName("Spring Boot").build(),
                    JobSkill.builder()
                            .jobId(7L).skillName("Java").build()
            ));

        List<JobResponseDTO> result =
            jobService.getSimilarJobs(5L, 5);

        assertThat(result)
            .extracting(JobResponseDTO::getId)
            .containsExactly(6L, 7L);
        }

        @Test
void getSimilarJobs_jobNotFound_throwsException() {

    when(jobRepository.findById(99L))
            .thenReturn(Optional.empty());

    assertThatThrownBy(() ->
            jobService.getSimilarJobs(99L, 5))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessageContaining("99");

    verify(jobRepository, never())
            .findRecommendationCandidates(
                    anyLong(), any(JobStatus.class),
                    any(Pageable.class));
}

@Test
void getSimilarJobs_noCandidates_returnsEmptyList() {

    when(jobRepository.findById(5L))
            .thenReturn(Optional.of(savedJob()));

    when(jobRepository.findRecommendationCandidates(
            eq(5L), eq(JobStatus.OPEN), any(Pageable.class)))
            .thenReturn(List.of());

    List<JobResponseDTO> result =
            jobService.getSimilarJobs(5L, 5);

    assertThat(result).isEmpty();

    verify(jobSkillRepository, never())
            .findByJobIdIn(anyList());
}

@Test
void getSimilarJobs_respectsRequestedLimit() {

    Job original = savedJob();

    Job candidate1 = savedJob();
    candidate1.setId(6L);

    Job candidate2 = savedJob();
    candidate2.setId(7L);

    when(jobRepository.findById(5L))
            .thenReturn(Optional.of(original));

    when(jobRepository.findRecommendationCandidates(
            eq(5L), eq(JobStatus.OPEN), any(Pageable.class)))
            .thenReturn(List.of(candidate1, candidate2));

    when(jobSkillRepository.findByJobIdIn(anyList()))
            .thenReturn(List.of());

    List<JobResponseDTO> result =
            jobService.getSimilarJobs(5L, 1);

    assertThat(result).hasSize(1);
}


@Test
void getSimilarJobs_filtersIrrelevantJobs() {

    Job original = savedJob();

    Job irrelevant = savedJob();
    irrelevant.setId(8L);
    irrelevant.setTitle("Graphic Designer");

    when(jobRepository.findById(5L))
            .thenReturn(Optional.of(original));

    when(jobRepository.findRecommendationCandidates(
            eq(5L), eq(JobStatus.OPEN), any(Pageable.class)))
            .thenReturn(List.of(irrelevant));

    when(jobSkillRepository.findByJobIdIn(anyList()))
            .thenReturn(List.of());

    List<JobResponseDTO> result =
            jobService.getSimilarJobs(5L, 5);

    assertThat(result).isEmpty();
}
@Test
void getSimilarJobs_fetchesSkillsInSingleBatch() {

    Job original = savedJob();
    Job candidate = savedJob();
    candidate.setId(6L);

    when(jobRepository.findById(5L))
            .thenReturn(Optional.of(original));

    when(jobRepository.findRecommendationCandidates(
            eq(5L), eq(JobStatus.OPEN), any(Pageable.class)))
            .thenReturn(List.of(candidate));

    when(jobSkillRepository.findByJobIdIn(anyList()))
            .thenReturn(List.of());

    jobService.getSimilarJobs(5L, 5);

    verify(jobSkillRepository, times(1))
            .findByJobIdIn(List.of(5L, 6L));

    verify(jobSkillRepository, never())
            .findByJobId(anyLong());
}




}
