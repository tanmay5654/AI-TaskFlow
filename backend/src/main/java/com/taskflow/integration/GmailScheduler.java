package com.taskflow.integration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component public class GmailScheduler {
 private final GmailService gmail;public GmailScheduler(GmailService gmail){this.gmail=gmail;}
 @Scheduled(initialDelay=60000,fixedDelay=86400000) public void syncConnectedMailboxes(){gmail.syncConnectedUsers();}
}
