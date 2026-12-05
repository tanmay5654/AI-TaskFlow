package com.taskflow.integration;
import java.time.LocalDate;
public record ExtractedTask(String title,String description,LocalDate dueDate,String priority) {}
