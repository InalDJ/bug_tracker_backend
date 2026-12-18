package com.helpdesk.ticket.dto;

public record CategoryRefDto(Long id, String name, Long parentId, String parentName) {
}
