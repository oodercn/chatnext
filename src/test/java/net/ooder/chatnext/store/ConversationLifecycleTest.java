package net.ooder.chatnext.store;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.Message;
import net.ooder.chatnext.model.StoredEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationLifecycleTest {

    @TempDir
    Path temp;

    private SqliteStore store;

    @BeforeEach
    void setUp() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("chatnext.db").toString());
        store = new SqliteStore(properties, new ObjectMapper());
        store.init();
    }

    @Test
    void renameSearchAndSoftDelete() {
        Conversation conversation = store.createConversation("旧标题");
        store.addMessage(conversation.id(), "user", "蓝鲸计划的内容");
        store.addMessage(conversation.id(), "assistant", "收到");

        assertTrue(store.renameConversation(conversation.id(), "新标题"));
        assertEquals("新标题", store.getConversation(conversation.id()).title());

        assertEquals(1, store.searchConversations("新标题").size());
        assertEquals(1, store.searchConversations("蓝鲸").size());
        assertEquals(0, store.searchConversations("不存在的词").size());

        assertTrue(store.softDeleteConversation(conversation.id()));
        assertNull(store.getConversation(conversation.id()));
        assertEquals(0, store.listConversations().size());
        assertEquals(1, store.listDeletedConversations().size());

        assertTrue(store.restoreConversation(conversation.id()));
        assertNotNull(store.getConversation(conversation.id()));
        assertEquals(1, store.listConversations().size());
    }

    @Test
    void eventsPaginationAndCount() {
        Conversation conversation = store.createConversation("事件分页");
        for (int i = 0; i < 5; i++) {
            store.addEvent(conversation.id(), "tool_call", java.util.Map.of("index", i));
        }
        List<StoredEvent> first = store.listEvents(conversation.id(), 0, 2);
        List<StoredEvent> second = store.listEvents(conversation.id(), 2, 2);
        assertEquals(2, first.size());
        assertEquals(2, second.size());
        assertEquals(5, store.countEvents(conversation.id()));
        assertEquals(0, first.get(0).data().get("index"));
        assertEquals(2, second.get(0).data().get("index"));
    }

    @Test
    void purgeRemovesMessagesAndEvents() {
        Conversation conversation = store.createConversation("待清理");
        Message message = store.addMessage(conversation.id(), "user", "hi");
        store.addEvent(conversation.id(), "complete", java.util.Map.of("ok", true));

        assertFalse(store.listMessages(conversation.id(), 10).isEmpty());
        store.deleteConversation(conversation.id());

        assertNull(store.getConversation(conversation.id()));
        assertTrue(store.listMessages(conversation.id(), 10).isEmpty());
        assertEquals(0, store.countEvents(conversation.id()));
        assertEquals(message.id(), message.id());
    }
}
