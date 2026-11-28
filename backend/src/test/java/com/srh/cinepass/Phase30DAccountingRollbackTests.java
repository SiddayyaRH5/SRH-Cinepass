package com.srh.cinepass;

import com.srh.cinepass.dto.CancelBookingRequest;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.CancellationService;
import com.srh.cinepass.service.RewardService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

/** Verifies that a ledger persistence failure rolls back the whole cancellation. */
class Phase30DAccountingRollbackTests extends TicketTestSupport {

    @MockitoBean
    private RewardService rewardService;

    @Autowired private BookingService bookingService;
    @Autowired private CancellationService cancellationService;

    @Test
    void accountingFailureRollsBackCancellationRefundAndSeatRelease() {
        LocalDateTime show = LocalDateTime.of(2026, 11, 20, 18, 0);
        testClock.set(show.minusHours(6));

        User customer = createUser("Rollback Customer", "USER");
        var movie = createMovie("Rollback Movie");
        var showEntity = createShow(movie, show);
        Booking b = createBooking(customer, showEntity, "PENDING", "PENDING");
        List<String> seats = new ArrayList<>(List.of("C1", "C2"));
        b.setSeatNumbers(seats);
        b.setNumberOfSeats(2);
        b.setTotalAmount(500.0);
        b = bookingRepository.saveAndFlush(b);
        b.setRazorpayOrderId("order_rollback_" + b.getId());
        b = bookingRepository.saveAndFlush(b);
        reserveSeatsForPayment(b);
        b = bookingRepository.findById(bookingService.confirmPaidBooking(
                b.getRazorpayOrderId(), "pay_rollback_" + b.getId()).getId()).orElseThrow();

        doThrow(new IllegalStateException("ledger write failed"))
                .when(rewardService).reverseEarnedPointsForTickets(
                        anyLong(), anyInt(), anyInt(), anyString());

        final Long bookingId = b.getId();
        CancelBookingRequest request = new CancelBookingRequest();
        request.setTicketIds(List.of(bookingCancellationUnitRepository
                .findAllByBookingId(bookingId).get(0).getId()));

        assertThatThrownBy(() -> cancellationService.cancel(
                bookingId, String.valueOf(customer.getId()), request, "rollback-key"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(bookingCancellationRepository.findAll()).isEmpty();
        assertThat(bookingRefundRepository.findAll()).isEmpty();
        assertThat(bookingCancellationUnitRepository.findAllByBookingId(b.getId()))
                .allMatch(unit -> "ACTIVE".equals(unit.getStatus()));
        assertThat(bookingRepository.findById(b.getId()).orElseThrow().getStatus())
                .isEqualTo("CONFIRMED");
    }
}
