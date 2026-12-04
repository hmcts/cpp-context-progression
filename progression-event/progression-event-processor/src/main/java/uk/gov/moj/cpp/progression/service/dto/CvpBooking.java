package uk.gov.moj.cpp.progression.service.dto;

import static java.util.Objects.isNull;

import uk.gov.moj.cpp.progression.common.BookingTypeDetails;

import java.util.Optional;

/**
 * The CVP booking type and joining details for a hearing. No toString: the joining details are credentials.
 */
public final class CvpBooking {

    public static final String VIDEO_CVP = "VIDCVP";
    public static final String TELEPHONE_CVP = "TELCVP";

    private final String bookingType;
    private final BookingTypeDetails bookingTypeDetails;

    private CvpBooking(final String bookingType, final BookingTypeDetails bookingTypeDetails) {
        this.bookingType = bookingType;
        this.bookingTypeDetails = bookingTypeDetails;
    }

    /**
     * @return a CVP booking only when the booking type is VIDCVP or TELCVP and joining details were recorded
     */
    public static Optional<CvpBooking> of(final String bookingType, final BookingTypeDetails bookingTypeDetails) {
        if (isNull(bookingTypeDetails) || !(VIDEO_CVP.equals(bookingType) || TELEPHONE_CVP.equals(bookingType))) {
            return Optional.empty();
        }
        return Optional.of(new CvpBooking(bookingType, bookingTypeDetails));
    }

    public String getBookingType() {
        return bookingType;
    }

    public boolean isTelephone() {
        return TELEPHONE_CVP.equals(bookingType);
    }

    /**
     * @return the telephone number for Telephone - CVP, otherwise null
     */
    public String getTelephoneNumber() {
        return isTelephone() ? bookingTypeDetails.getTelephoneNumber() : null;
    }

    /**
     * @return the joining link for Video - CVP, otherwise null
     */
    public String getJoiningLink() {
        return isTelephone() ? null : bookingTypeDetails.getJoiningLink();
    }

    public String getPin() {
        return bookingTypeDetails.getPin();
    }
}
