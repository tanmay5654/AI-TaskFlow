package com.taskflow.integration;
import java.util.List;
public interface TaskExtractionProvider { List<ExtractedTask> extract(String subject,String body); }
