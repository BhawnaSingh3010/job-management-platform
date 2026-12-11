package com.jobplatform.service;

import java.util.List;

import com.jobplatform.exception.ResourceNotFoundException;
import com.jobplatform.model.Job;
import com.jobplatform.model.JobStatus;
import com.jobplatform.repository.JobRepository;

public class JobService {
    private final JobRepository repository;

    public JobService(JobRepository repository) {
        this.repository = repository;
    }

    public Job createJob(String title, String description, String company, String location, double salary) {
        Job job = new Job(title, description, company, location, salary);
        return repository.save(job);
    }

    public Job getJob(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Job Not Found:" + id));

    }

    public List<Job> listJobs() {
        return repository.findAll();

    }

    public Job publishJob(Long id) {
        Job job = getJob(id);
        job.changeStatus(JobStatus.OPEN);
        return job;
    }

    public Job closeJob(Long id) {
        Job job = getJob(id);
        job.changeStatus(JobStatus.CLOSED);
        return job;
    }

    public void deleteJob(Long id) {
        if (!repository.deleteById(id)) {
            throw new ResourceNotFoundException("job not found:" + id);
        }
    }
}
