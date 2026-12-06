package com.jobplatform.repository;
import java.util.List;
import java.util.Optional;
import com.jobplatform.model.Job;

public interface JobRepository {
    Job save(Job job);
    Optional<Job> findById(Long id);
    List<Job> findAll();
    boolean deleteById(Long id);
    
} 