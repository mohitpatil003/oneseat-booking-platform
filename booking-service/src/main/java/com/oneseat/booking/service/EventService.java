package com.oneseat.booking.service;

import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;

public interface EventService {

    EventResponse createEvent(CreateEventRequest request);
}
