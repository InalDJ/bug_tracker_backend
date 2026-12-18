package com.helpdesk.ticket.dto;

public record RatingRequest(Integer score, String comment, Long version) {
}
