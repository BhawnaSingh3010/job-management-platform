package com.jobplatform;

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
    }
}
