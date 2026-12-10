package com.example.demo.dto;

/** A saved report with its Markdown rendered to safe HTML. */
public record ReportView(String id, String title, String html, long createdAt) {
}
