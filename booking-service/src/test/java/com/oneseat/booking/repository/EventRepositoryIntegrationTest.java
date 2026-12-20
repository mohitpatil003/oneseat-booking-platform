
package com.oneseat.booking.repository;

import com.oneseat.booking.AbstractIntegrationTest;
import com.oneseat.booking.entity.Event;
import com.oneseat.booking.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EventRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private EventRepository eventRepository;

    @Test
    void shouldPersistAndRetrieveEvent() {

        Event event = new Event(
                UUID.randomUUID(),
                "Test Event",
                Instant.now(),
                100
        );

        Event savedEvent = eventRepository.saveAndFlush(event);

        assertThat(savedEvent.getId()).isEqualTo(event.getId());

        Event retrievedEvent = eventRepository.findById(event.getId())
                .orElseThrow();

        assertThat(retrievedEvent.getName()).isEqualTo("Test Event");
        assertThat(retrievedEvent.getSeatCount()).isEqualTo(100);
    }
}
