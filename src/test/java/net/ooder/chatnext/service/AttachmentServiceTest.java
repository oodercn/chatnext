package net.ooder.chatnext.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.AttachmentInfo;
import net.ooder.chatnext.store.AttachmentStore;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttachmentServiceTest {

    @TempDir
    Path temp;

    private AttachmentService service;

    @BeforeEach
    void setUp() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("chatnext.db").toString());
        AttachmentStore store = new AttachmentStore(properties);
        store.init();
        service = new AttachmentService(store, new ObjectMapper());
    }

    @Test
    void uploadsAndListsMarkdown() {
        AttachmentInfo info = service.upload("c1", "notes.md",
                "# 标题\n正文内容".getBytes(StandardCharsets.UTF_8));
        assertEquals("md", info.format());
        assertEquals(1, service.list("c1").size());
        assertTrue(info.preview().contains("标题"));
    }

    @Test
    void sameFileNameUpsertsInsteadOfDuplicating() {
        service.upload("c1", "a.txt", "one".getBytes(StandardCharsets.UTF_8));
        service.upload("c1", "a.txt", "one two three".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, service.list("c1").size());
        assertEquals(13, service.list("c1").get(0).charCount());
    }

    @Test
    void rejectsUnsupportedType() {
        assertThrows(IllegalArgumentException.class,
                () -> service.upload("c1", "a.json", "{}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void parsesPdfText() throws Exception {
        byte[] pdf = samplePdf("Hello PDF");
        AttachmentInfo info = service.upload("c1", "sample.pdf", pdf);
        assertEquals("pdf", info.format());
        assertTrue(service.text(info.id()).orElse("").contains("Hello PDF"));
    }

    @Test
    void buildsContextsFromFrontendJsonAndPersists() {
        var contexts = service.contextsFromJson(
                "[{\"fileName\":\"a.txt\",\"format\":\"txt\",\"rawText\":\"附件正文\"}]", "c9");
        assertEquals(1, contexts.size());
        assertEquals("附件正文", contexts.get(0).text());
        assertEquals(1, service.list("c9").size());
    }

    private byte[] samplePdf(String text) throws Exception {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(PDType1Font.HELVETICA, 12);
                content.newLineAtOffset(72, 700);
                content.showText(text);
                content.endText();
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
