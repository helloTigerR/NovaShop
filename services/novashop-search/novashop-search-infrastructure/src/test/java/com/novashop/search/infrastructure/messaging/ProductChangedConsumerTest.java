package com.novashop.search.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.repository.SearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ProductChangedConsumerTest {

    private SearchRepository repository;
    private ProductChangedConsumer consumer;

    @BeforeEach
    void setUp() {
        repository = mock(SearchRepository.class);
        consumer = new ProductChangedConsumer(repository, new ObjectMapper());
    }

    @Test
    void changedEventBuildsAndUpsertsDocument() {
        consumer.onMessage("""
                {"id":"01JTEST","data":{"productId":"10001","changeType":"UPDATED",
                  "title":"无线降噪耳机","categoryId":"20002","minPriceAmount":9950,
                  "coverUrl":"https://cdn.example.com/p.jpg","salesCount":1234,
                  "status":"ON_SALE","version":2}}
                """);

        ArgumentCaptor<ProductDocument> captor = ArgumentCaptor.forClass(ProductDocument.class);
        verify(repository).upsert(captor.capture());
        ProductDocument doc = captor.getValue();
        assertEquals("10001", doc.getProductId());
        assertEquals("无线降噪耳机", doc.getTitle());
        assertEquals(9950, doc.getPriceAmount());
        assertEquals(1234, doc.getSalesCount());
        assertEquals(2, doc.getVersion());
        assertNull(doc.getCategoryName());
        verify(repository, never()).delete(any());
    }

    @Test
    void deletedEventRemovesDocument() {
        consumer.onMessage("""
                {"id":"01JTEST","data":{"productId":"10001","changeType":"DELETED","version":3}}
                """);

        verify(repository).delete("10001");
        verify(repository, never()).upsert(any());
    }
}
