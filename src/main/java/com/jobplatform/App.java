package com.jobplatform;

import com.jobplatform.model.Job;
import com.jobplatform.model.JobStatus;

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
        } catch (IllegalStateException e) {
            System.out.println("Blocked: " + e.getMessage());
        }

        try {
             new Job("", "Some description", "Acme Tech", "Pune", 1000);
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid job: " + e.getMessage());

        }
    }
}
