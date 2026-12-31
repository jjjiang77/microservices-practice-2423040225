package com.zjgsu.jby;

import com.zjgsu.jby.messaging.PurchaseEventPublisher;
import com.zjgsu.jby.service.PurchaseService.Order;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OutboxTest {
    final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    final JdbcTemplate db = new JdbcTemplate();
    final Order order = new Order(1,2,3,4,"教材", BigDecimal.TEN,"CREATING",null,null);
    PurchaseEventPublisher publisher;
    TransactionTemplate tx;

    @BeforeEach void setup() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        db.setDataSource(source);
        new ResourceDatabasePopulator(new FileSystemResource("../../database/purchase/03-outbox.sql")).execute(source);
        db.execute("CREATE TABLE t_order(id BIGINT PRIMARY KEY,status VARCHAR(30))");
        db.update("INSERT INTO t_order VALUES(1,'CREATING')");
        publisher = new PurchaseEventPublisher(db,rabbit,"exchange","key");
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    }

    void complete() {
        tx.executeWithoutResult(s -> publisher.complete(order,"CREATING","PENDING_HANDOVER"));
    }

    @Test void insertFailureRollsBackOrder() {
        db.execute("DROP TABLE purchase_outbox");
        assertThrows(org.springframework.dao.DataAccessException.class,this::complete);
        assertEquals("CREATING",db.queryForObject("SELECT status FROM t_order",String.class));
    }

    @Test void retryKeepsIdentityUntilConfirmed() {
        complete();
        complete();
        String id = db.queryForObject("SELECT event_id FROM purchase_outbox",String.class);
        doThrow(new IllegalStateException("offline")).doAnswer(call -> {
            Message message = call.getArgument(2);
            assertEquals(id,message.getMessageProperties().getMessageId());
            CorrelationData data = call.getArgument(3);
            data.getFuture().complete(new CorrelationData.Confirm(true,null));
            return null;
        }).when(rabbit).send(eq("exchange"),eq("key"),any(Message.class),any(CorrelationData.class));
        publisher.relay();
        assertEquals(id,db.queryForObject("SELECT event_id FROM purchase_outbox",String.class));
        publisher.relay();
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM purchase_outbox",Integer.class));
    }

    @Test void ackWithReturnedMessageStaysPending() {
        complete();
        doAnswer(call -> {
            CorrelationData data = call.getArgument(3);
            data.setReturned(new org.springframework.amqp.core.ReturnedMessage(
                    call.getArgument(2),312,"NO_ROUTE","exchange","key"));
            data.getFuture().complete(new CorrelationData.Confirm(true,null));
            return null;
        }).when(rabbit).send(eq("exchange"),eq("key"),any(Message.class),any(CorrelationData.class));
        publisher.relay();
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM purchase_outbox",Integer.class));
    }
}
