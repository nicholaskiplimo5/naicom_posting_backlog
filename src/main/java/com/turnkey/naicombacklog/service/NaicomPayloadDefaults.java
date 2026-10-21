package com.turnkey.naicombacklog.service;

import com.turnkey.naicombacklog.dto.ClientRequestDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomBuildingAttributesDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomInsuredInfoDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomPolicyDto;
import com.turnkey.naicombacklog.enums.NaicomProduct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Fills in, just before a policy is posted or endorsed, the values NAICOM rejects as missing or
 * invalid, so a policy with poor client data still posts rather than sitting in the backlog.
 * Each default below is the one agreed for a specific NAICOM rejection, e.g.
 * "1125: Policy auto phone postcode is invalid" (phone) or
 * "1823: Policy misc holder address postcode is invalid" (address line and post code).
 * <p>
 * A value is only replaced when it is missing or fails a local check that mirrors NAICOM's, so a
 * policy with good data posts exactly as it is stored. Which customer field ends up in NAICOM's
 * AddressLine / PostCode differs by product line (see the per-product group builders in
 * {@link NaicomPostingService}), so the address defaults are applied per product.
 */
@Component
@Slf4j
public class NaicomPayloadDefaults {

    static final String DEFAULT_PHONE = "7080627000";
    static final String DEFAULT_EMAIL = "insure@leadway.com";
    static final String DEFAULT_ADDRESS_LINE = "121/123 Funso Williams Avenue, Iponri";
    static final String DEFAULT_POST_CODE = "100218";
    static final String DEFAULT_CITY = "Surulere";
    static final String DEFAULT_STATE = "Lagos";
    static final String DEFAULT_BUILDING_DOOR_NUMBER = "202";
    static final String DEFAULT_YEAR_OF_MANUFACTURE = "2000";
    static final String DEFAULT_VESSEL_NAME = "Pirate 2";
    static final String DEFAULT_VESSEL_REG_NO = "AC0008";
    static final String DEFAULT_VESSEL_TYPE = "Boat";
    static final String DEFAULT_VESSEL_MODEL = "SCC";

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");
    /** Nigerian post codes are six digits. */
    private static final Pattern POST_CODE = Pattern.compile("^\\d{6}$");
    /** A single number: optional leading +, then 10 to 14 digits once separators are removed. */
    private static final Pattern PHONE = Pattern.compile("^\\+?\\d{10,14}$");
    private static final Pattern PHONE_SEPARATORS = Pattern.compile("[\\s().-]");
    private static final Pattern YEAR = Pattern.compile("^\\d{4}$");
    private static final Set<String> PLACEHOLDERS = Set.of("N/A", "NA", "NULL", "NONE", "NIL", "-", ".");

    /**
     * The 36 states and the FCT, keyed by upper-case letters only, so "Akwa-Ibom", "AKWA IBOM"
     * and "Lagos State" all resolve to their state.
     */
    private static final Map<String, String> STATES = Map.ofEntries(
            Map.entry("ABIA", "Abia"), Map.entry("ADAMAWA", "Adamawa"), Map.entry("AKWAIBOM", "Akwa Ibom"),
            Map.entry("ANAMBRA", "Anambra"), Map.entry("BAUCHI", "Bauchi"), Map.entry("BAYELSA", "Bayelsa"),
            Map.entry("BENUE", "Benue"), Map.entry("BORNO", "Borno"), Map.entry("CROSSRIVER", "Cross River"),
            Map.entry("DELTA", "Delta"), Map.entry("EBONYI", "Ebonyi"), Map.entry("EDO", "Edo"),
            Map.entry("EKITI", "Ekiti"), Map.entry("ENUGU", "Enugu"), Map.entry("GOMBE", "Gombe"),
            Map.entry("IMO", "Imo"), Map.entry("JIGAWA", "Jigawa"), Map.entry("KADUNA", "Kaduna"),
            Map.entry("KANO", "Kano"), Map.entry("KATSINA", "Katsina"), Map.entry("KEBBI", "Kebbi"),
            Map.entry("KOGI", "Kogi"), Map.entry("KWARA", "Kwara"), Map.entry("LAGOS", "Lagos"),
            Map.entry("NASARAWA", "Nasarawa"), Map.entry("NASSARAWA", "Nasarawa"), Map.entry("NIGER", "Niger"),
            Map.entry("OGUN", "Ogun"), Map.entry("ONDO", "Ondo"), Map.entry("OSUN", "Osun"),
            Map.entry("OYO", "Oyo"), Map.entry("PLATEAU", "Plateau"), Map.entry("RIVERS", "Rivers"),
            Map.entry("SOKOTO", "Sokoto"), Map.entry("TARABA", "Taraba"), Map.entry("YOBE", "Yobe"),
            Map.entry("ZAMFARA", "Zamfara"), Map.entry("FCT", "FCT"), Map.entry("ABUJA", "FCT"),
            Map.entry("FCTABUJA", "FCT"), Map.entry("FEDERALCAPITALTERRITORY", "FCT"));

    /**
     * Applies every default that applies to this policy, in place.
     *
     * @return the names of the fields that were defaulted, empty when the policy needed none.
     */
    public List<String> apply(NaicomPolicyDto policy) {
        List<String> applied = new ArrayList<>();
        NaicomProduct product = policy.getNaicom_product();
        if (policy.getPolicy_number() != null) {
            // Sent as PolicyInternalID, where stray whitespace cannot help
            // ("1019: Policy internal id is invalid").
            policy.setPolicy_number(policy.getPolicy_number().trim());
        }

        ClientRequestDto customer = policy.getCustomer();
        if (customer != null) {
            applyContactDefaults(customer, applied);
            applyNameDefaults(customer, applied);
            if (product != null) {
                applyAddressDefaults(product, customer, applied);
                if (sendsCityAndState(product)) {
                    applyCityAndStateDefaults(customer, applied);
                }
            }
        }

        if (product == NaicomProduct.ENGINEERING || product == NaicomProduct.ENGINEER || product == NaicomProduct.OIL) {
            // "1311: Policy engineer contractor name is invalid" - fall back to the client's name.
            if (!isValidName(policy.getContractor_name()) && customer != null) {
                String name = firstValidName(customer.getName(), joinNames(customer.getFirst_name(), customer.getLast_name()));
                if (name != null) {
                    policy.setContractor_name(name);
                    applied.add("contractor_name");
                }
            }
            // The contractor post code is read from the same client column as the principal's.
            set(applied, "post_code", !isValidPostCode(policy.getPost_code()), () -> DEFAULT_POST_CODE, policy::setPost_code);
        }

        if (product == NaicomProduct.FIRE && policy.getBuilding_details() != null) {
            applyBuildingDefaults(policy.getBuilding_details(), applied);
        }

        if (policy.getInsured_info() != null) {
            for (NaicomInsuredInfoDto insured : policy.getInsured_info()) {
                if (product == NaicomProduct.AUTO) {
                    // "1156: Vehicle #1 - Policy auto vehicle manufacture year is invalid"
                    set(applied, "year_of_manufacture", !isValidYear(insured.getYear_of_manufacture()),
                            () -> DEFAULT_YEAR_OF_MANUFACTURE, insured::setYear_of_manufacture);
                } else if (product == NaicomProduct.MARINE || product == NaicomProduct.AVIATION) {
                    set(applied, "vessel_name", isBlank(insured.getVessel_name()), () -> DEFAULT_VESSEL_NAME, insured::setVessel_name);
                    set(applied, "vessel_reg_no", isBlank(insured.getVessel_reg_no()), () -> DEFAULT_VESSEL_REG_NO, insured::setVessel_reg_no);
                    set(applied, "vessel_type", isBlank(insured.getVessel_type()), () -> DEFAULT_VESSEL_TYPE, insured::setVessel_type);
                    set(applied, "vessel_model", isBlank(insured.getVessel_model()), () -> DEFAULT_VESSEL_MODEL, insured::setVessel_model);
                }
            }
        }

        if (!applied.isEmpty()) {
            log.info("Defaulted invalid/missing NAICOM fields for batch {}: {}", policy.getPolicy_batch_no(), applied);
        }
        return applied;
    }

    /** Phone and email are sent for every product line that has a contact. */
    private void applyContactDefaults(ClientRequestDto customer, List<String> applied) {
        String phone = cleanPhone(customer.getPhone_number());
        if (phone == null) {
            customer.setPhone_number(DEFAULT_PHONE);
            applied.add("phone_number");
        } else {
            customer.setPhone_number(phone);
        }

        String email = customer.getEmail_address() == null ? null : customer.getEmail_address().trim();
        if (email == null || !EMAIL.matcher(email).matches()) {
            customer.setEmail_address(DEFAULT_EMAIL);
            applied.add("email_address");
        } else {
            customer.setEmail_address(email);
        }
    }

    /**
     * "1803: Policy misc holder personal first name is invalid": first name = last name = name,
     * and the other way round - each missing part is filled from the others.
     */
    private void applyNameDefaults(ClientRequestDto customer, List<String> applied) {
        String first = customer.getFirst_name();
        String last = customer.getLast_name();
        String name = customer.getName();

        if (!isValidName(first)) {
            String fallback = firstValidName(last, name);
            if (fallback != null) {
                customer.setFirst_name(fallback);
                applied.add("first_name");
            }
        }
        if (!isValidName(last)) {
            String fallback = firstValidName(first, name);
            if (fallback != null) {
                customer.setLast_name(fallback);
                applied.add("last_name");
            }
        }
        if (!isValidName(name)) {
            String fallback = firstValidName(joinNames(first, last));
            if (fallback != null) {
                customer.setName(fallback);
                applied.add("name");
            }
        }
    }

    /**
     * Address line and post code, mapped to the customer field each product line actually sends
     * as NAICOM's AddressLine / PostCode.
     */
    private void applyAddressDefaults(NaicomProduct product, ClientRequestDto customer, List<String> applied) {
        switch (product) {
            // AddressLine <- residential_address, PostCode <- postal_address (digits only).
            // "1122: Policy auto address postcode is missing" / "Insured postal Code cannot be null".
            case AUTO, BOND -> {
                if (isBlank(customer.getPostal_address())) {
                    customer.setPostal_address(DEFAULT_POST_CODE);
                    customer.setResidential_address(DEFAULT_ADDRESS_LINE);
                    applied.add("postal_address");
                    applied.add("residential_address");
                } else {
                    set(applied, "residential_address", isBlank(customer.getResidential_address()),
                            () -> DEFAULT_ADDRESS_LINE, customer::setResidential_address);
                }
            }
            // AddressLine <- postal_address, PostCode <- address_code.
            // "1509: Policy marine owner postcode is invalid" - the post code alone.
            case MARINE, AVIATION -> {
                set(applied, "address_code", !isValidPostCode(customer.getAddress_code()),
                        () -> DEFAULT_POST_CODE, customer::setAddress_code);
                set(applied, "postal_address", isBlank(customer.getPostal_address()),
                        () -> DEFAULT_ADDRESS_LINE, customer::setPostal_address);
            }
            // AddressLine <- postal_address, PostCode <- address_code.
            // "1823: Policy misc holder address postcode is invalid" and
            // "1309: Policy engineer principal postcode is invalid" - address line and post code.
            case MISCELLANEOUS, ENGINEERING, ENGINEER, OIL -> {
                if (!isValidPostCode(customer.getAddress_code())) {
                    customer.setAddress_code(DEFAULT_POST_CODE);
                    customer.setPostal_address(DEFAULT_ADDRESS_LINE);
                    applied.add("address_code");
                    applied.add("postal_address");
                } else {
                    set(applied, "postal_address", isBlank(customer.getPostal_address()),
                            () -> DEFAULT_ADDRESS_LINE, customer::setPostal_address);
                }
            }
            // PersonalAddress <- postal_address.
            case CASUALTY, ACCIDENT -> set(applied, "postal_address", isBlank(customer.getPostal_address()),
                    () -> DEFAULT_ADDRESS_LINE, customer::setPostal_address);
            default -> {
                // FIRE sends no customer address.
            }
        }
    }

    /**
     * "1121: Policy auto address state is invalid" / "1821: Policy misc holder address state is
     * invalid": an unrecognised state takes the city with it, since the pair has to agree.
     */
    private void applyCityAndStateDefaults(ClientRequestDto customer, List<String> applied) {
        String state = customer.getState() == null ? null : customer.getState().trim();
        String canonical = state == null ? null
                : STATES.get(state.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "").replaceAll("STATE$", ""));
        if (canonical == null) {
            customer.setState(DEFAULT_STATE);
            customer.setCity(DEFAULT_CITY);
            applied.add("state");
            applied.add("city");
            return;
        }
        if (!STATES.containsKey(state.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", ""))) {
            // Recognised only once a "State" suffix was dropped - send the plain state name.
            customer.setState(canonical);
        }
        set(applied, "city", isBlank(customer.getCity()), () -> DEFAULT_CITY, customer::setCity);
    }

    /** "TEX-400: Building city/state/Address line/door number/post code cannot be null." */
    private void applyBuildingDefaults(NaicomBuildingAttributesDto building, List<String> applied) {
        set(applied, "building_city", isBlank(building.getBuilding_city()), () -> DEFAULT_CITY, building::setBuilding_city);
        set(applied, "building_state", isBlank(building.getBuilding_state()), () -> DEFAULT_STATE, building::setBuilding_state);
        set(applied, "building_address_line", isBlank(building.getBuilding_address_line()),
                () -> DEFAULT_ADDRESS_LINE, building::setBuilding_address_line);
        set(applied, "building_door_number", isBlank(building.getBuilding_door_number()),
                () -> DEFAULT_BUILDING_DOOR_NUMBER, building::setBuilding_door_number);
        set(applied, "building_post_code", isBlank(building.getBuilding_post_code()),
                () -> DEFAULT_POST_CODE, building::setBuilding_post_code);
    }

    /** Product lines whose payload carries the customer's CityLGA / State. */
    private static boolean sendsCityAndState(NaicomProduct product) {
        return switch (product) {
            case AUTO, BOND, MARINE, AVIATION, MISCELLANEOUS, ENGINEERING, ENGINEER, OIL -> true;
            default -> false;
        };
    }

    private static void set(List<String> applied, String field, boolean condition,
                            Supplier<String> value, Consumer<String> setter) {
        if (condition) {
            setter.accept(value.get());
            applied.add(field);
        }
    }

    /** The phone number with separators removed, or null when it is not a single valid number. */
    static String cleanPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String cleaned = PHONE_SEPARATORS.matcher(phone.trim()).replaceAll("");
        if (!PHONE.matcher(cleaned).matches() || cleaned.replace("+", "").chars().distinct().count() == 1) {
            // The second check rejects fillers like 0000000000.
            return null;
        }
        return cleaned;
    }

    static boolean isValidPostCode(String postCode) {
        return postCode != null && POST_CODE.matcher(postCode.trim()).matches();
    }

    static boolean isValidYear(String year) {
        if (year == null || !YEAR.matcher(year.trim()).matches()) {
            return false;
        }
        int value = Integer.parseInt(year.trim());
        return value >= 1900 && value <= Year.now().getValue() + 1;
    }

    /** A name NAICOM can use: not blank, not a placeholder, has a letter and no digits. */
    static boolean isValidName(String name) {
        if (isBlank(name) || PLACEHOLDERS.contains(name.trim().toUpperCase(Locale.ROOT))) {
            return false;
        }
        return name.chars().anyMatch(Character::isLetter) && name.chars().noneMatch(Character::isDigit);
    }

    private static String firstValidName(String... candidates) {
        for (String candidate : candidates) {
            if (isValidName(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }

    private static String joinNames(String first, String last) {
        String joined = ((isValidName(first) ? first.trim() : "") + " " + (isValidName(last) ? last.trim() : "")).trim();
        return joined.isEmpty() ? null : joined;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
