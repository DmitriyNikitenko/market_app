package com.marketapp.auth.dto;

public class ErrorResponse {

    private String details;

    public ErrorResponse() {
    }

    public ErrorResponse(String details) {
        this.details = details;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }
}