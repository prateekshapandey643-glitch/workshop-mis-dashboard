package com.invenlogic.workshopmis.dto;

// Request body for PUT .../flagged/{id}/review (review workflow, 2026-08-07).
// reviewed defaults true via the setter's own field default below since most
// callers are marking something reviewed, not un-reviewing it; the frontend
// always sends it explicitly either way.
public class ReviewRequestDTO {

    private boolean reviewed = true;
    private String reviewedBy;
    private String reviewNote;

    public ReviewRequestDTO() {
    }

    public boolean isReviewed() {
        return reviewed;
    }

    public void setReviewed(boolean reviewed) {
        this.reviewed = reviewed;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(String reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }
}
