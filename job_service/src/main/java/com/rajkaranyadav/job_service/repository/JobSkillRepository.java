package com.rajkaranyadav.job_service.repository;

import com.rajkaranyadav.job_service.entities.JobSkill;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobSkillRepository extends JpaRepository<JobSkill, Long> {

    List<JobSkill> findByJobId(Long jobId);

    List<JobSkill> findByJobIdIn(List<Long> jobIds);

    void deleteByJobId(Long jobId);
}