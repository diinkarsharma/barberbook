package com.barberbook.dev;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The demo shops, barbers and services for the "dev" profile. Everything here is FICTIONAL: the shop names,
 * people and addresses are made up for the demo and are not real businesses.
 *
 * Login handles become emails: "arjun" -> arjun@barberbook.local. All demo accounts share DEMO_PASSWORD.
 */
final class DemoCatalog {

    private DemoCatalog() {
    }

    record ShopSpec(String ownerHandle, String ownerName, String name, String city, String area, String address,
                    String tagline, Tier tier, List<BarberSpec> barbers) {
    }

    record BarberSpec(String handle, String name, String specialty, Shift shift) {
    }

    record ServiceSpec(String name, int minutes, int rupees) {
        String priceDisplay() {
            return "Rs " + rupees;
        }
    }

    /** A weekly pattern: the same hours and one break on each listed day. */
    record Shift(Set<DayOfWeek> days, LocalTime start, LocalTime end, LocalTime breakStart, LocalTime breakEnd) {
    }

    /** Price level of a shop. Decides which services it offers and what they cost. */
    enum Tier {
        BUDGET(List.of(
                new ServiceSpec("Haircut", 30, 250),
                new ServiceSpec("Beard Trim", 15, 100),
                new ServiceSpec("Haircut + Beard", 45, 320),
                new ServiceSpec("Shave", 20, 120),
                new ServiceSpec("Head Massage", 20, 150),
                new ServiceSpec("Kids Cut", 20, 180))),
        MID(List.of(
                new ServiceSpec("Haircut", 30, 300),
                new ServiceSpec("Skin Fade", 45, 400),
                new ServiceSpec("Beard Trim", 15, 150),
                new ServiceSpec("Haircut + Beard", 45, 400),
                new ServiceSpec("Clean Shave", 20, 150),
                new ServiceSpec("Hair Colour", 60, 800),
                new ServiceSpec("Head Massage", 20, 200),
                new ServiceSpec("Kids Cut", 20, 200))),
        PREMIUM(List.of(
                new ServiceSpec("Haircut", 45, 650),
                new ServiceSpec("Skin Fade", 45, 800),
                new ServiceSpec("Beard Sculpt & Hot Towel", 30, 500),
                new ServiceSpec("Haircut + Beard", 60, 1000),
                new ServiceSpec("Hair Colour", 75, 1800),
                new ServiceSpec("Hair Spa", 45, 1400),
                new ServiceSpec("Keratin Treatment", 120, 4500),
                new ServiceSpec("Groom's Package", 120, 3500),
                new ServiceSpec("Head Massage", 30, 450)));

        final List<ServiceSpec> services;

        Tier(List<ServiceSpec> services) {
            this.services = services;
        }
    }

    // ---- Weekly shift patterns ----
    private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);
    private static final Set<DayOfWeek> MON_SAT = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY);
    private static final Set<DayOfWeek> TUE_SUN = EnumSet.range(DayOfWeek.TUESDAY, DayOfWeek.SUNDAY);
    private static final Set<DayOfWeek> MON_FRI = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    private static final Set<DayOfWeek> WED_MON = EnumSet.complementOf(EnumSet.of(DayOfWeek.TUESDAY));
    private static final Set<DayOfWeek> FRI_SUN = EnumSet.range(DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);

    /** Arjun's original pattern. */
    static final Shift DAY = shift(MON_SAT, "10:00", "19:00", "13:30", "14:15");
    /** Bala's original pattern. */
    static final Shift LATE_WEEK = shift(TUE_SUN, "11:00", "20:00", "15:00", "15:30");
    /** Chetan's original pattern. */
    static final Shift EARLY_ALL_WEEK = shift(EVERY_DAY, "09:00", "17:00", "12:00", "12:30");
    static final Shift EVENING = shift(EVERY_DAY, "12:00", "21:30", "16:00", "16:30");
    static final Shift OFFICE_HOURS = shift(MON_FRI, "08:00", "16:00", "12:00", "12:45");
    static final Shift CLOSED_TUESDAY = shift(WED_MON, "10:30", "20:30", "14:30", "15:15");
    static final Shift WEEKEND = shift(FRI_SUN, "09:00", "21:00", "14:00", "15:00");
    static final Shift NIGHT = shift(EVERY_DAY, "14:00", "22:00", "18:00", "18:30");

    static final List<ShopSpec> SHOPS = List.of(
            // ---------------- Noida ----------------
            new ShopSpec("meera", "Meera (Owner)", "Fade Factory", "Noida", "Sector 18",
                    "Shop 14, Central Market, Sector 18, Noida",
                    "Sharp fades and proper beard work, right in the middle of Sector 18 market.", Tier.MID, List.of(
                    new BarberSpec("arjun", "Arjun", "Skin fades and tapers", DAY),
                    new BarberSpec("bala", "Bala", "Classic scissor cuts", LATE_WEEK),
                    new BarberSpec("imran", "Imran", "Beard design and line-ups", EVENING))),
            new ShopSpec("kiran", "Kiran (Owner)", "Kings Cuts", "Noida", "Sector 62",
                    "Ground floor, Ithum Plaza, Sector 62, Noida",
                    "Quick, honest cuts for the office crowd. In and out in thirty minutes.", Tier.BUDGET, List.of(
                    new BarberSpec("chetan", "Chetan", "Quick clean cuts", EARLY_ALL_WEEK),
                    new BarberSpec("suresh", "Suresh", "Hot-towel shaves", NIGHT))),
            new ShopSpec("rohan", "Rohan Mehta", "The Gentlemen's Lounge", "Noida", "Sector 137",
                    "Unit 3, Retail Arcade, Sector 137, Noida",
                    "Leather chairs, hot towels and an espresso while you wait.", Tier.PREMIUM, List.of(
                    new BarberSpec("kabir", "Kabir", "Pompadours and textured crops", CLOSED_TUESDAY),
                    new BarberSpec("yusuf", "Yusuf", "Straight-razor shaves", EVENING),
                    new BarberSpec("dev", "Dev", "Colour and highlights", DAY))),
            new ShopSpec("sana", "Sana Qureshi", "Blade Republic", "Noida", "Sector 150",
                    "Shop 7, Green Boulevard, Sector 150, Noida",
                    "Modern cuts for the new towers of Sector 150. Families welcome.", Tier.MID, List.of(
                    new BarberSpec("nikhil", "Nikhil", "Fades and line-ups", LATE_WEEK),
                    new BarberSpec("rahul", "Rahul", "Kids' cuts", OFFICE_HOURS),
                    new BarberSpec("salman", "Salman", "Beard sculpting", WEEKEND))),
            new ShopSpec("vikram", "Vikram Bhalla", "Urban Clipper", "Noida", "Sector 93",
                    "Shop 21, Sector 93 Market, Noida",
                    "The neighbourhood barber: no fuss, fair prices, open late.", Tier.BUDGET, List.of(
                    new BarberSpec("deepak", "Deepak", "Short back and sides", EARLY_ALL_WEEK),
                    new BarberSpec("sunil", "Sunil", "Late-evening cuts", NIGHT),
                    new BarberSpec("ajay", "Ajay", "Buzz cuts and crew cuts", CLOSED_TUESDAY))),
            new ShopSpec("neha", "Neha Kapoor", "Sharp Society", "Noida", "Sector 50",
                    "Shop 9, Sector 50 Market, Noida",
                    "Precise cuts and calm vibes, a short walk from the metro.", Tier.MID, List.of(
                    new BarberSpec("harsh", "Harsh", "Side parts and slick-backs", DAY),
                    new BarberSpec("om", "Om", "Curly and wavy hair", EVENING))),
            // ---------------- Delhi ----------------
            new ShopSpec("aditya", "Aditya Rao", "Clipper Theory", "Delhi", "Hauz Khas Village",
                    "First floor, Hauz Khas Village, New Delhi",
                    "Creative cuts above the village lanes. Bring a reference photo.", Tier.PREMIUM, List.of(
                    new BarberSpec("rhea", "Rhea", "Textured crops and perms", LATE_WEEK),
                    new BarberSpec("aarav", "Aarav", "Skin fades", EVENING),
                    new BarberSpec("mohit", "Mohit", "Beard architecture", CLOSED_TUESDAY),
                    new BarberSpec("tenzin", "Tenzin", "Long hair and layers", WEEKEND))),
            new ShopSpec("farhan", "Farhan Ali", "Old Quarter Barbers", "Delhi", "Connaught Place",
                    "Block F, Inner Circle, Connaught Place, New Delhi",
                    "Old-school craft under the colonnades of CP.", Tier.MID, List.of(
                    new BarberSpec("zaid", "Zaid", "Classic side parts", DAY),
                    new BarberSpec("gurpreet", "Gurpreet", "Beard care and styling", EARLY_ALL_WEEK),
                    new BarberSpec("vinod", "Vinod", "Hot-towel shaves", OFFICE_HOURS))),
            new ShopSpec("ishita", "Ishita Sen", "Mane Street", "Delhi", "Rajouri Garden",
                    "Shop 32, Main Market, Rajouri Garden, New Delhi",
                    "Big-market energy, bold styles and colour that lasts.", Tier.MID, List.of(
                    new BarberSpec("jasmeet", "Jasmeet", "Colour and highlights", LATE_WEEK),
                    new BarberSpec("lakshay", "Lakshay", "Trendy fades", EVENING),
                    new BarberSpec("prateek", "Prateek", "Late-night touch-ups", NIGHT))),
            new ShopSpec("karan", "Karan Malhotra", "The Razor Room", "Delhi", "Saket",
                    "Shop 5, Saket District Centre, New Delhi",
                    "A quiet, dark-wood studio for a slow, perfect shave.", Tier.PREMIUM, List.of(
                    new BarberSpec("ayaan", "Ayaan", "Straight-razor shaves", CLOSED_TUESDAY),
                    new BarberSpec("siddharth", "Siddharth", "Executive cuts", DAY),
                    new BarberSpec("raghav", "Raghav", "Beard sculpting", EVENING))),
            new ShopSpec("tanya", "Tanya Gill", "Crown & Comb", "Delhi", "Lajpat Nagar",
                    "Shop 11, Central Market, Lajpat Nagar II, New Delhi",
                    "Busy market, fast chairs. Walk-ins all day.", Tier.BUDGET, List.of(
                    new BarberSpec("pawan", "Pawan", "Quick trims", EARLY_ALL_WEEK),
                    new BarberSpec("mukesh", "Mukesh", "Evening walk-ins", NIGHT))),
            // ---------------- Gurugram ----------------
            new ShopSpec("devansh", "Devansh Arora", "Cyber Cuts", "Gurugram", "DLF Cyber Hub",
                    "Ground floor, DLF Cyber Hub, Gurugram",
                    "Lunch-break cuts for Cyber City. Book a slot, skip the wait.", Tier.PREMIUM, List.of(
                    new BarberSpec("arnav", "Arnav", "Express lunch-break cuts", OFFICE_HOURS),
                    new BarberSpec("kunal", "Kunal", "Skin fades", EVENING),
                    new BarberSpec("shiv", "Shiv", "Business cuts", DAY))),
            new ShopSpec("zoya", "Zoya Khan", "Gilded Groom", "Gurugram", "Golf Course Road",
                    "Shop 2, Sector 54, Golf Course Road, Gurugram",
                    "Wedding-season specialists: groom packages, keratin and colour.", Tier.PREMIUM, List.of(
                    new BarberSpec("veer", "Veer", "Groom packages", CLOSED_TUESDAY),
                    new BarberSpec("ansh", "Ansh", "Classic cuts", LATE_WEEK),
                    new BarberSpec("mira", "Mira", "Colour and keratin", EVENING))),
            new ShopSpec("manish", "Manish Yadav", "Fringe & Fade", "Gurugram", "Sector 29",
                    "Shop 18, Leisure Valley Road, Sector 29, Gurugram",
                    "Fresh fades before a night out in Sector 29.", Tier.MID, List.of(
                    new BarberSpec("yash", "Yash", "Night-out fades", NIGHT),
                    new BarberSpec("rohit", "Rohit", "Textured fringes", LATE_WEEK),
                    new BarberSpec("tushar", "Tushar", "Weekend specials", WEEKEND))),
            new ShopSpec("ritu", "Ritu Sharma", "Midnight Fade", "Gurugram", "Sohna Road",
                    "Shop 4, Sohna Road Market, Sector 49, Gurugram",
                    "Open till late every night of the week.", Tier.BUDGET, List.of(
                    new BarberSpec("sameer", "Sameer", "Late-night cuts", NIGHT),
                    new BarberSpec("ankit", "Ankit", "Beard trims", EVENING))),
            new ShopSpec("aman", "Aman Sethi", "Noir & Brass", "Gurugram", "DLF Phase 4",
                    "Shop 27, Galleria Market, DLF Phase 4, Gurugram",
                    "Black chairs, brass mirrors, and the best hot towel in Gurugram.", Tier.PREMIUM, List.of(
                    new BarberSpec("reyansh", "Reyansh", "Signature fades", DAY),
                    new BarberSpec("ishaan", "Ishaan", "Hot-towel shaves", CLOSED_TUESDAY),
                    new BarberSpec("parth", "Parth", "Modern classics", EVENING))));

    /** Customer accounts: handle and display name. */
    static final List<List<String>> CUSTOMERS = List.of(List.of("ravi", "Ravi"), List.of("priya", "Priya"));

    private static Shift shift(Set<DayOfWeek> days, String start, String end, String breakStart, String breakEnd) {
        return new Shift(days, LocalTime.parse(start), LocalTime.parse(end), LocalTime.parse(breakStart),
                LocalTime.parse(breakEnd));
    }
}
