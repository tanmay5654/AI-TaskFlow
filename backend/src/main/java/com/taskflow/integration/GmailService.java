package com.taskflow.integration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.sql.Timestamp;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service public class GmailService {
 private static final Logger log=LoggerFactory.getLogger(GmailService.class);
 private final JdbcTemplate db;private final TokenCipher cipher;private final TaskExtractionProvider extractor;
 private final String clientId,clientSecret,redirectUri;private final RestClient google;
 public GmailService(JdbcTemplate db,TokenCipher cipher,TaskExtractionProvider extractor,ObjectMapper json,@Value("${app.google-client-id}")String clientId,@Value("${app.google-client-secret}")String clientSecret,@Value("${app.google-redirect-uri}")String redirectUri){this.db=db;this.cipher=cipher;this.extractor=extractor;this.clientId=clientId;this.clientSecret=clientSecret;this.redirectUri=redirectUri;var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build());factory.setReadTimeout(java.time.Duration.ofSeconds(25));this.google=RestClient.builder().requestFactory(factory).build();}
 public String authorizationUrl(String state){requireGoogle();return "https://accounts.google.com/o/oauth2/v2/auth?client_id="+enc(clientId)+"&redirect_uri="+enc(redirectUri)+"&response_type=code&scope="+enc("https://www.googleapis.com/auth/gmail.readonly https://www.googleapis.com/auth/userinfo.email")+"&access_type=offline&prompt=consent&state="+enc(state);}
 private String enc(String value){return java.net.URLEncoder.encode(value,StandardCharsets.UTF_8);}
 private void requireGoogle(){if(clientId.isBlank()||clientSecret.isBlank())throw new IllegalStateException("Google OAuth client settings are not configured");}
 public void callback(UUID user,String code){requireGoogle();JsonNode token=retry(()->google.post().uri("https://oauth2.googleapis.com/token").header("Content-Type","application/x-www-form-urlencoded").body("code="+enc(code)+"&client_id="+enc(clientId)+"&client_secret="+enc(clientSecret)+"&redirect_uri="+enc(redirectUri)+"&grant_type=authorization_code").retrieve().body(JsonNode.class));
  String access=token.path("access_token").asText(),refresh=token.path("refresh_token").asText();if(access.isBlank())throw new IllegalStateException("Google OAuth did not return an access token");
  if(refresh.isBlank()){List<String> previous=db.query("select encrypted_refresh_token from gmail_connections where user_id=?",(rs,n)->rs.getString(1),user);if(!previous.isEmpty()&&previous.get(0)!=null)refresh=cipher.decrypt(previous.get(0));}
  String email=retry(()->google.get().uri("https://www.googleapis.com/oauth2/v2/userinfo").header("Authorization","Bearer "+access).retrieve().body(JsonNode.class)).path("email").asText("");
  long expires=Instant.now().plusSeconds(Math.max(60,token.path("expires_in").asLong(3600))).getEpochSecond();
  db.update("insert into gmail_connections(user_id,encrypted_access_token,encrypted_refresh_token,expires_at,email_address,status,connected_at) values(?,?,?,?,?,'CONNECTED',now()) on conflict(user_id) do update set encrypted_access_token=excluded.encrypted_access_token,encrypted_refresh_token=coalesce(excluded.encrypted_refresh_token,gmail_connections.encrypted_refresh_token),expires_at=excluded.expires_at,email_address=excluded.email_address,status='CONNECTED',connected_at=now()",user,cipher.encrypt(access),refresh.isBlank()?null:cipher.encrypt(refresh),Timestamp.from(Instant.ofEpochSecond(expires)),email);
 }
 private String accessToken(UUID user){Map<String,Object> c=db.queryForMap("select encrypted_access_token,encrypted_refresh_token,expires_at,status from gmail_connections where user_id=?",user);if(!"CONNECTED".equals(c.get("status")))throw new IllegalStateException("Gmail authorization is disconnected");Timestamp expiry=(Timestamp)c.get("expires_at");if(expiry!=null&&expiry.toInstant().isAfter(Instant.now().plusSeconds(90)))return cipher.decrypt((String)c.get("encrypted_access_token"));
  String refreshEncrypted=(String)c.get("encrypted_refresh_token");if(refreshEncrypted==null)throw new IllegalStateException("Gmail connection needs reauthorization");String refresh=cipher.decrypt(refreshEncrypted);JsonNode token;try{token=retry(()->google.post().uri("https://oauth2.googleapis.com/token").header("Content-Type","application/x-www-form-urlencoded").body("client_id="+enc(clientId)+"&client_secret="+enc(clientSecret)+"&refresh_token="+enc(refresh)+"&grant_type=refresh_token").retrieve().body(JsonNode.class));}catch(RestClientResponseException e){if(e.getStatusCode().is4xxClientError()&&e.getStatusCode().value()!=429)db.update("update gmail_connections set status='REAUTH_REQUIRED' where user_id=?",user);throw new IllegalStateException("Google authorization must be renewed");}String access=token.path("access_token").asText();if(access.isBlank())throw new IllegalStateException("Google token refresh failed");long exp=Instant.now().plusSeconds(token.path("expires_in").asLong(3600)).getEpochSecond();db.update("update gmail_connections set encrypted_access_token=?,expires_at=? where user_id=?",cipher.encrypt(access),Timestamp.from(Instant.ofEpochSecond(exp)),user);return access;
 }
 @Transactional public Map<String,Object> sync(UUID user){String token=accessToken(user);int seen=0,created=0,failed=0;String page=null;List<Timestamp> previous=db.query("select last_synced_at from gmail_connections where user_id=?",(rs,n)->rs.getTimestamp(1),user);Timestamp last=previous.isEmpty()?null:previous.get(0);String query=last==null?"newer_than:30d":"after:"+last.toInstant().getEpochSecond();
  final String gmailQuery="in:inbox "+query;do{final String pageToken=page;JsonNode listing=retry(()->google.get().uri(uri->{var b=uri.scheme("https").host("gmail.googleapis.com").path("/gmail/v1/users/me/messages").queryParam("q",gmailQuery).queryParam("maxResults",100);if(pageToken!=null)b.queryParam("pageToken",pageToken);return b.build();}).header("Authorization","Bearer "+token).retrieve().body(JsonNode.class));
   for(JsonNode ref:listing.path("messages")){seen++;String id=ref.path("id").asText();int inserted=db.update("insert into processed_emails(id,user_id,message_id,state) values(?,?,?,'PROCESSING') on conflict(user_id,message_id) do update set state='PROCESSING',last_error=null where processed_emails.state='FAILED'",UUID.randomUUID(),user,id);if(inserted==0)continue;
    try{JsonNode msg=retry(()->google.get().uri("https://gmail.googleapis.com/gmail/v1/users/me/messages/"+enc(id)+"?format=full").header("Authorization","Bearer "+token).retrieve().body(JsonNode.class));String subject=header(msg,"Subject"),body=body(msg.path("payload"));if(body.length()>12000)body=body.substring(0,12000);List<ExtractedTask> tasks=extractor.extract(subject,body);int index=0;
     for(ExtractedTask task:tasks){String key=index+++"-"+task.title().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-");java.sql.Date due=task.dueDate()==null?null:java.sql.Date.valueOf(task.dueDate());String normalized=task.title().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");boolean dup=!db.queryForList("select id from tasks where user_id=? and lower(regexp_replace(title,'[^a-zA-Z0-9]','','g'))=? and due_date is not distinct from ?",user,normalized,due).isEmpty();
      created+=db.update("insert into task_suggestions(id,user_id,message_id,extraction_key,title,description,due_date,priority,state,possible_duplicate) values(?,?,?,?,?,?,?,?,'PENDING',?) on conflict do nothing",UUID.randomUUID(),user,id,key,task.title(),task.description(),due,task.priority(),dup);}
     db.update("update processed_emails set state='DONE',subject=?,processed_at=now(),last_error=null where user_id=? and message_id=?",subject,user,id);
    }catch(Exception e){failed++;db.update("update processed_emails set state='FAILED',last_error='Message processing failed' where user_id=? and message_id=?",user,id);}
   }
   page=listing.path("nextPageToken").isMissingNode()?null:listing.path("nextPageToken").asText(null);
  }while(page!=null);
  if(failed==0)db.update("update gmail_connections set last_synced_at=now() where user_id=?",user);return Map.of("messagesSeen",seen,"suggestionsCreated",created,"failedMessages",failed);
 }
 private String header(JsonNode msg,String name){for(JsonNode h:msg.path("payload").path("headers"))if(name.equalsIgnoreCase(h.path("name").asText()))return h.path("value").asText("");return "";}
 private <T>T retry(Supplier<T> call){RuntimeException last=null;for(int n=0;n<3;n++)try{return call.get();}catch(RuntimeException e){last=e;boolean transientFailure=!(e instanceof RestClientResponseException response)||response.getStatusCode().value()==429||response.getStatusCode().is5xxServerError();if(!transientFailure)throw e;log.warn("Transient Google API failure, attempt {} of 3",n+1);if(n<2)try{Thread.sleep(200L*(1L<<n));}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException("Google request interrupted");}}throw new IllegalStateException("Google request failed after bounded retries",last);}
 private String body(JsonNode part){String mime=part.path("mimeType").asText("");if(mime.startsWith("text/")&&part.path("body").hasNonNull("data")){try{return new String(Base64.getUrlDecoder().decode(part.path("body").path("data").asText()),StandardCharsets.UTF_8);}catch(Exception ignored){return "";}}
  StringBuilder out=new StringBuilder();for(JsonNode child:part.path("parts")){if(child.path("filename").asText().isBlank())out.append(body(child)).append('\n');}return out.toString();}
 @Transactional public void disconnect(UUID user){List<String> tokens=db.query("select encrypted_refresh_token from gmail_connections where user_id=?",(rs,n)->rs.getString(1),user);if(!tokens.isEmpty()&&tokens.get(0)!=null)try{String t=cipher.decrypt(tokens.get(0));google.post().uri("https://oauth2.googleapis.com/revoke").header("Content-Type","application/x-www-form-urlencoded").body("token="+enc(t)).retrieve().toBodilessEntity();}catch(Exception ignored){}db.update("update tasks set source_message_id=null where user_id=? and source='GMAIL_AI'",user);db.update("delete from task_suggestions where user_id=?",user);db.update("delete from processed_emails where user_id=?",user);db.update("delete from gmail_connections where user_id=?",user);}
 @Transactional public int syncConnectedUsers(){List<UUID> users=db.query("select user_id from gmail_connections where status='CONNECTED'",(rs,n)->(UUID)rs.getObject(1));int total=0;for(UUID u:users)try{total+=((Number)sync(u).get("suggestionsCreated")).intValue();}catch(Exception e){log.warn("Scheduled Gmail sync failed for account {} ({})",u,e.getClass().getSimpleName());}return total;}
}
