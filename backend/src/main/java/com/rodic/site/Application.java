package com.rodic.site;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@SpringBootApplication
public class Application {
  public static void main(String[] args) {
    SpringApplication.run(Application.class, args);
  }

  @Bean
  CommandLineRunner seed(JdbcTemplate db, Api api, @Value("${rodic.demo}") boolean demo,
      @Value("${rodic.demo-password}") String demoPassword) {
    return args -> {
      if (!demo) return;
      var enc = new BCryptPasswordEncoder();
      for (String[] u :
          new String[][] {
            {"contractor", "Aarav Sharma", "CONTRACTOR"},
            {"engineer", "Priya Singh", "ENGINEER"},
            {"engineer2", "Arjun Mehta", "ENGINEER"},
            {"admin", "Site Administrator", "ADMIN"}
          })
        db.update(
            "INSERT INTO app_user VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
            u[0],
            u[1],
            u[2],
            enc.encode(demoPassword));
      if (db.queryForObject("SELECT count(*) FROM rfi", Integer.class) == 0) {
        var actor =
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "engineer",
                "",
                java.util.List.of(
                    new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_ENGINEER")));
        for (int i = 0; i < 6; i++) {
          var id = java.util.UUID.randomUUID();
          db.update(
              "INSERT INTO"
                  + " rfi(id,owner,package_name,chainage_from,chainage_to,layer,description,status,round,engineers,submitted_at)"
                  + " VALUES(?,'contractor',?,?,?,'WMM',?,'Submitted',1,ARRAY['engineer','engineer2'],now()-(?"
                  + " * interval '1 hour'))",
              id,
              "Package 0" + (i % 2 + 1),
              12300 + i * 250,
              12550 + i * 250,
              "Demo: check compaction and surface levels before the next layer.",
              i * 30);
          if (i == 3 || i == 4) {
            var decision = i == 3 ? "Approved" : "Rejected";
            var manifest =
                new Api.Manifest(
                    java.util.UUID.randomUUID(),
                    id,
                    1,
                    1,
                    1,
                    java.time.Instant.now().minusSeconds(3600).toString(),
                    "Asia/Kolkata",
                    decision,
                    "Seeded demonstration inspection",
                    i == 4 ? "Compaction requires correction before the next layer." : "",
                    null,
                    null,
                    null,
                    null,
                    "Seeded sample; no GPS measurement",
                    java.util.List.of());
            api.manifest(manifest, actor);
            api.finish(manifest.id(), actor);
          }
          if (i == 5)
            db.update("UPDATE rfi SET status='Draft',round=0,submitted_at=null WHERE id=?", id);
        }
      }
    };
  }
}
