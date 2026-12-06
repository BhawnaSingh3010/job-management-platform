package com.jobplatform.repository;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.jobplatform.model.Job;

public class InMemoryJobRepository implements JobRepository {
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    @Override
    public Job save(Job job) {
        if (job.getId() == null) {
            job.setId(idSequence.incrementAndGet());
        }
        jobs.put(job.getId(), job);
        return job;
    }

    @Override
    public Optional<Job> findById(Long id) {
        return Optional.ofNullable(jobs.get(id));
    }

    @Override
    public List<Job> findAll() {
        return new ArrayList<>(jobs.values());
    }

    @Override
    public boolean deleteById(Long id) {
        return jobs.remove(id) != null;
    }

}
