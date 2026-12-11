package com.jobplatform.model;

import java.time.LocalDateTime;
import java.util.Objects;

import com.jobplatform.exception.InvalidStatusTransitionException;

/**
 * STEP 1 - the Job entity. Read GUIDE.md -> Step 1 for the concepts.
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

    // ---------------------------------------------------------------
    // TODO 1 - Constructor
    // Three jobs, in this order:
    //   1. validate  -> a Job with bad data can never exist
    //   2. copy the parameters into the fields
    //   3. set the fields the caller must NOT choose (status, createdAt)
    // `id` is left null: the repository assigns it in Step 2.
    // ---------------------------------------------------------------
    public Job(String title, String description, String company, String location, double salary) {
        // 1. Validate. Check null FIRST: calling isBlank() on null would crash
        //    with a NullPointerException. `||` stops as soon as the left side is true.
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Title must not be blank");
        }
        if (company == null || company.isBlank()) {
            throw new IllegalArgumentException("Company must not be blank");
        }
         if (location == null || location.isBlank()) {
            throw new IllegalArgumentException("Location must not be blank");
        }
        if (salary < 0) {
            throw new IllegalArgumentException("Salary cannot be negative: " + salary);
        }

        // 2. Copy parameters. `this.title` = the field, `title` = the parameter.
        this.title = title;
        this.description = description;
        this.company = company;
        this.location = location;
        this.salary = salary;

        // 3. Server-controlled fields.
        this.status = JobStatus.DRAFT;          // every job starts as a draft
        this.createdAt = LocalDateTime.now();   // set here, so nobody can fake it
    }

    // ---------------------------------------------------------------
    // TODO 2 - Getters (read access for everyone)
    // Setters - decided field by field:
    //   createdAt -> NO setter: it must never change after creation.
    //   status    -> NO setter: changes have rules, so use changeStatus() (TODO 3).
    //   id        -> setId(), but only ONCE: the repository assigns it when saving,
    //                and after that it must never change (see setId below).
    //   title, description, company, location, salary -> no setters for now.
    //       Add them only when a feature needs editing (Week 2: PUT /api/jobs/{id}),
    //       and repeat the constructor's validation inside them.
    // ---------------------------------------------------------------
    public Long getId() {
        return id;
    }

    /**
     * Called only by the repository when the job is first saved.
     * An id is the job's identity (equals/hashCode use it), so it can be
     * set exactly once and never changed or cleared afterwards.
     */
    public void setId(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Id must not be null");
        }
        if (this.id != null) {
            throw new IllegalStateException("Id is already set: " + this.id);
        }
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getCompany() {
        return company;
    }

    public String getLocation() {
        return location;
    }

    public double getSalary() {
        return salary;
    }

    public JobStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    // ---------------------------------------------------------------
    // TODO 3 - Status changes go through ONE method that enforces the rules.
    // The rule itself lives in JobStatus.canTransitionTo(); this method just asks it.
    //   bad input (null)          -> InvalidStatusTransitionException
    //   valid input, wrong state  -> InvalidStatusTransitionException (e.g. CLOSED -> OPEN)
    // ---------------------------------------------------------------
    public void changeStatus(JobStatus newStatus) {
        if (newStatus == null) {
            throw new IllegalArgumentException("New status must not be null");
        }
        if (!status.canTransitionTo(newStatus)) {
            throw new InvalidStatusTransitionException(
                    "Cannot change job status from " + status + " to " + newStatus);
        }
        this.status = newStatus;
    }

    // ---------------------------------------------------------------
    // TODO 4 - equals() and hashCode(), using ONLY the id.
    // Two Job objects represent the same job if they have the same id.
    //
    // Watch out: a new job has id == null. Two DIFFERENT unsaved jobs must not
    // count as equal just because both ids are null, so a null id is only equal
    // to the very same object.
    //
    // Always override both together: HashMap uses hashCode() to pick a bucket,
    // then equals() to find the object inside it. If equal objects had different
    // hash codes, HashMap would look in the wrong bucket and never find them.
    // ---------------------------------------------------------------
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;                      // same object in memory
        }
        if (o == null || getClass() != o.getClass()) {
            return false;                     // null, or not a Job
        }
        Job other = (Job) o;                  // safe: we checked the class above
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        // Same field as equals(). Objects.hashCode(null) returns 0, so this is null-safe.
        return Objects.hashCode(id);
    }

    // ---------------------------------------------------------------
    // TODO 5 - toString(): called automatically by System.out.println(job).
    // Without it you'd see something useless like "com.jobplatform.model.Job@1b6d3586".
    // Description is left out on purpose: it can be very long.
    // ---------------------------------------------------------------
    @Override
    public String toString() {
        return "Job{id=" + id
                + ", title='" + title + '\''
                + ", company='" + company + '\''
                + ", location='" + location + '\''
                + ", salary=" + salary
                + ", status=" + status
                + ", createdAt=" + createdAt
                + '}';
    }
}
