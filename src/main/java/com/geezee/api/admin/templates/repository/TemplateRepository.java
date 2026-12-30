package com.geezee.api.admin.templates.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.admin.templates.domain.TemplateRows.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Repository
public class TemplateRepository {
    private final JdbcSupport jdbc;

    public TemplateRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public List<EmailSummary> listEmails() {
        return jdbc.rows("select code,name,description,kind from email_templates order by name",
                (r, n) -> new EmailSummary(r.getString("code"), r.getString("name"), r.getString("description"), r.getString("kind")));
    }

    public List<DocumentSummary> listDocuments() {
        return jdbc.rows("select code,name,description from document_templates order by name",
                (r, n) -> new DocumentSummary(r.getString("code"), r.getString("name"), r.getString("description")));
    }

    public Email findEmail(String code) {
        return jdbc.one("select * from email_templates where code=?", this::email, code);
    }

    public Document findDocument(String code) {
        return jdbc.one("select * from document_templates where code=?", this::document, code);
    }

    public Email updateEmail(String code, EmailEdit patch) {
        var updates = new Updates();
        updates.add("name=?", patch.name());
        updates.add("description=?", patch.description());
        updates.add("subject=?", patch.subject());
        updates.add("text_body=?", patch.textBody());
        updates.add("html_body=?", patch.htmlBody());
        updates.add("sample_variables=cast(? as jsonb)", jdbc.writeJson(patch.sampleVariables()));
        return jdbc.one(updates.sql("email_templates", code), this::email, updates.values.toArray());
    }

    public Document updateDocument(String code, DocumentEdit patch) {
        var updates = new Updates();
        updates.add("name=?", patch.name());
        updates.add("description=?", patch.description());
        updates.add("html_template=?", patch.htmlTemplate());
        updates.add("css_styles=?", patch.cssStyles());
        updates.add("sample_variables=cast(? as jsonb)", jdbc.writeJson(patch.sampleVariables()));
        return jdbc.one(updates.sql("document_templates", code), this::document, updates.values.toArray());
    }

    private static class Updates {
        final List<String> fields = new ArrayList<>();
        final List<Object> values = new ArrayList<>();
        void add(String column, Object value) {
            if (value != null) {
                fields.add(column); values.add(value);
            }
        }
        String sql(String table, String code) {
            values.add(code);
            return "update " + table + " set " + String.join(",",fields) + ",updated_at=now() where code=? returning *";
        }
    }

    public void seedEmail(String code, String name, String description, String kind, String layoutCode,
                          String subject, String textBody, String htmlBody, String sampleVariables) {
        jdbc.update("""
                    insert into email_templates(code,name,description,kind,layout_code,subject,text_body,html_body,sample_variables)
                    values (?,?,?,cast(? as email_template_kind),?,?,?,?,cast(? as jsonb)) on conflict (code) do nothing
                    """, code, name, description, kind, layoutCode, subject, textBody, htmlBody, sampleVariables);
    }

    /** Gives an older row the sample values its preview has gained since. Samples the owner edited stay. */
    public void addEmailSamples(String code, String samples) {
        jdbc.update("""
                update email_templates set sample_variables=cast(? as jsonb)||sample_variables
                where code=? and not jsonb_exists_all(sample_variables,array(select jsonb_object_keys(cast(? as jsonb))))
                """, samples, code, samples);
    }

    public void seedDocument(String code, String name, String description, String htmlTemplate, String cssStyles,
                             String sampleVariables) {
        jdbc.update("""
                    insert into document_templates(code,name,description,html_template,css_styles,sample_variables)
                    values (?,?,?,?,?,cast(? as jsonb)) on conflict (code) do nothing
                    """, code, name, description, htmlTemplate, cssStyles, sampleVariables);
    }

    private Email email(ResultSet r, int n) throws SQLException {
        return new Email(r.getString("code"), r.getString("name"), r.getString("description"), r.getString("kind"),
                r.getString("layout_code"), r.getString("subject"), r.getString("text_body"), r.getString("html_body"),
                jdbc.readJson(r, "sample_variables"), r.getBoolean("is_system"), JdbcSupport.instant(r, "updated_at"));
    }

    private Document document(ResultSet r, int n) throws SQLException {
        return new Document(r.getString("code"), r.getString("name"), r.getString("description"), r.getString("html_template"),
                r.getString("css_styles"), jdbc.readJson(r, "sample_variables"), r.getBoolean("is_system"),
                JdbcSupport.instant(r, "updated_at"));
    }
}
