package com.jobplatform;

import com.jobplatform.exception.InvalidStatusTransitionException;
import com.jobplatform.model.Job;
import com.jobplatform.model.JobStatus;
import com.jobplatform.repository.InMemoryJobRepository;
import com.jobplatform.repository.JobRepository;

/**
 * Entry point. In Step 5 this becomes a console menu.
 * In Week 2 it gets replaced by a Spring Boot application class.
 */
public class App {

    public static void main(String[] args) {
        System.out.println("Job Management Platform - Week 1");

        // Quick sanity check that the project compiles and runs:
        for (JobStatus status : JobStatus.values()) {
            System.out.println(status + " -> " + status.getDisplayName());
        }

        // TODO (Step 1): create a Job here and print it once your Job class is done.
        Job job = new Job("Java Developer", "Build REST APIs", "Acme Tech", "Pune", 1200000);
        System.out.println(job);
        job.changeStatus(JobStatus.OPEN);
        System.out.println("After Publish:" + job.getStatus());
        job.changeStatus(JobStatus.CLOSED);
        System.out.println("After close:" + job.getStatus());
        try {
            job.changeStatus(JobStatus.OPEN);
        } catch (InvalidStatusTransitionException e) {
            System.out.println("Blocked: " + e.getMessage());
        }

        try {
            new Job("", "Some description", "Acme Tech", "Pune", 1000);
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid job: " + e.getMessage());
        }
        JobRepository repo = new InMemoryJobRepository();
        Job job1 = repo.save(new Job("Backend Developer", "Build APIs", "Acme Tech", "Pune", 1500000));
        System.out.println("Saved: " + job1);
        Job job2 = repo.save(new Job("Frontend Developer", "Build APIs", "Infosys", "BLR", 1800000));
        System.out.println("Saved: " + job2);
        Job job3 = repo.save(new Job("Data Engineer", "Build APIs", "TCS", "PUNE", 2000000));
        System.out.println("Saved: " + job3);
                System.out.println("Find id 2: " + repo.findById(2L));
        System.out.println("Find id 99: " + repo.findById(99L));
        System.out.println("Total jobs: " + repo.findAll().size());
        System.out.println("Delete id 1: " + repo.deleteById(1L));
        System.out.println("Delete id 1 again: " + repo.deleteById(1L));
        System.out.println("Total jobs now: " + repo.findAll().size());

    }

}
