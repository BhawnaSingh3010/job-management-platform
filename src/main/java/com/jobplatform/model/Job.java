package com.jobplatform.model;

import java.time.LocalDateTime;

/**
 * STEP 1 - YOU implement this class. Read GUIDE.md -> Step 1 first.
 *
 * A Job is the core "entity" of our platform. In Week 3 this exact class
 * becomes a database table via Hibernate, so design it carefully now.
 */
public class Job {

    private Long id;                 // assigned by the repository, not by the caller
    private String title;
    private String description;
    private String company;
    private String location;
    private double salary;
    private JobStatus status;
    private LocalDateTime createdAt;

    // TODO 1: Write a constructor that takes title, description, company, location, salary.
    //         - status should start as DRAFT
    //         - createdAt should be LocalDateTime.now()
    //         - validate inputs: title/company must not be blank, salary must not be negative.
    //           Throw IllegalArgumentException with a clear message if invalid.

    // TODO 2: Add getters for all fields.
    //         Think: which fields should have setters? (Hint: should anyone change createdAt?)

    // TODO 3: Add a method  changeStatus(JobStatus newStatus)
    //         Use JobStatus.canTransitionTo(...) and throw IllegalStateException if not allowed.

    // TODO 4: Override equals() and hashCode() using ONLY the id.
    //         Interview question: why must equals and hashCode be overridden together?

    // TODO 5: Override toString() so printing a Job shows something readable.
}
