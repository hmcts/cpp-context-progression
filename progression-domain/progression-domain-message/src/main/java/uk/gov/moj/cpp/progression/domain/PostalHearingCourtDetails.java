package uk.gov.moj.cpp.progression.domain;

@SuppressWarnings("PMD.BeanMembersShouldSerialize")
public class PostalHearingCourtDetails {

    private String courtName;
    private String courtNameWelsh;
    private String courtroomName;
    private String courtroomNameWelsh;
    private String hearingDate;
    private String hearingTime;
    private PostalAddress courtAddress;
    private PostalAddress courtAddressWelsh;
    // CVP fields, absent for face-to-face; credentials are kept out of toString
    private String bookingType;
    private String telephoneNumber;
    private String joiningLink;
    private String pin;

    public PostalHearingCourtDetails(final String courtName, final String courtNameWelsh, final String courtroomName, final String courtroomNameWelsh,  final String hearingDate, final String hearingTime, final PostalAddress courtAddress, final PostalAddress courtAddressWelsh) {
        this.courtName = courtName;
        this.courtNameWelsh = courtNameWelsh;
        this.courtroomName = courtroomName;
        this.courtroomNameWelsh = courtroomNameWelsh;
        this.hearingDate = hearingDate;
        this.hearingTime = hearingTime;
        this.courtAddress = courtAddress;
        this.courtAddressWelsh = courtAddressWelsh;
    }

    @SuppressWarnings({"squid:S00107"})
    public PostalHearingCourtDetails(final String courtName, final String courtNameWelsh, final String courtroomName, final String courtroomNameWelsh, final String hearingDate, final String hearingTime,
                                     final PostalAddress courtAddress, final PostalAddress courtAddressWelsh,
                                     final String bookingType, final String telephoneNumber, final String joiningLink, final String pin) {
        this(courtName, courtNameWelsh, courtroomName, courtroomNameWelsh, hearingDate, hearingTime, courtAddress, courtAddressWelsh);
        this.bookingType = bookingType;
        this.telephoneNumber = telephoneNumber;
        this.joiningLink = joiningLink;
        this.pin = pin;
    }

    public String getCourtroomName() {
        return courtroomName;
    }

    public String getCourtroomNameWelsh() {
        return courtroomNameWelsh;
    }

    public String getCourtName() {
        return courtName;
    }

    public String getCourtNameWelsh() {
        return courtNameWelsh;
    }

    public String getHearingDate() {
        return hearingDate;
    }

    public String getHearingTime() {
        return hearingTime;
    }

    public PostalAddress getCourtAddress() {
        return courtAddress;
    }

    public PostalAddress getCourtAddressWelsh() {
        return courtAddressWelsh;
    }

    public String getBookingType() {
        return bookingType;
    }

    public String getTelephoneNumber() {
        return telephoneNumber;
    }

    public String getJoiningLink() {
        return joiningLink;
    }

    public String getPin() {
        return pin;
    }

    @Override
    public String toString() {
        return "PostalHearingCourtDetails{" +
                "courtName='" + courtName + '\'' +
                ", courtNameWelsh=" + courtNameWelsh +
                "courtroomName='" + courtroomName + '\'' +
                ", courtroomNameWelsh=" + courtroomNameWelsh +
                ", hearingDate=" + hearingDate +
                ", hearingTime=" + hearingTime +
                ", courtAddress=" + courtAddress +
                ", courtAddressWelsh=" + courtAddressWelsh +
                ", bookingType=" + bookingType +
                '}';
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {

        private String courtName;

        private String courtNameWelsh;

        private String courtroomName;

        private String courtroomNameWelsh;

        private String hearingDate;

        private String hearingTime;

        private PostalAddress courtAddress;

        private PostalAddress courtAddressWelsh;

        private String bookingType;

        private String telephoneNumber;

        private String joiningLink;

        private String pin;

        public Builder withCourtroomName(final String courtroomName) {
            this.courtroomName = courtroomName;
            return this;
        }

        public Builder withCourtroomNameWelsh(final String courtroomNameWelsh) {
            this.courtroomNameWelsh = courtroomNameWelsh;
            return this;
        }

        public Builder withCourtName(final String courtName) {
            this.courtName = courtName;
            return this;
        }

        public Builder withCourtNameWelsh(final String courtNameWelsh) {
            this.courtNameWelsh = courtNameWelsh;
            return this;
        }

        public Builder withHearingDate(final String hearingDate) {
            this.hearingDate = hearingDate;
            return this;
        }

        public Builder withHearingTime(final String hearingTime) {
            this.hearingTime = hearingTime;
            return this;
        }

        public Builder withCourtAddress(final PostalAddress courtAddress) {
            this.courtAddress = courtAddress;
            return this;
        }

        public Builder withCourtAddressWelsh(final PostalAddress courtAddressWelsh) {
            this.courtAddressWelsh = courtAddressWelsh;
            return this;
        }

        public Builder withBookingType(final String bookingType) {
            this.bookingType = bookingType;
            return this;
        }

        public Builder withTelephoneNumber(final String telephoneNumber) {
            this.telephoneNumber = telephoneNumber;
            return this;
        }

        public Builder withJoiningLink(final String joiningLink) {
            this.joiningLink = joiningLink;
            return this;
        }

        public Builder withPin(final String pin) {
            this.pin = pin;
            return this;
        }

        public PostalHearingCourtDetails build() {
            return new PostalHearingCourtDetails(courtName, courtNameWelsh, courtroomName, courtroomNameWelsh, hearingDate, hearingTime, courtAddress, courtAddressWelsh,
                    bookingType, telephoneNumber, joiningLink, pin);
        }

    }
}
