package com.turnkey.naicombacklog.service;

import com.turnkey.naicombacklog.dto.ClientRequestDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomBuildingAttributesDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomInsuredInfoDto;
import com.turnkey.naicombacklog.dto.naicom.NaicomPolicyDto;
import com.turnkey.naicombacklog.enums.NaicomProduct;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NaicomPayloadDefaultsTest {

    private final NaicomPayloadDefaults defaults = new NaicomPayloadDefaults();

    private static ClientRequestDto goodCustomer() {
        return ClientRequestDto.builder()
                .first_name("PATIENCE").last_name("OKAFOR").name("PATIENCE OKAFOR")
                .phone_number("+2348023637671").email_address("admin@kadvreg.net")
                .postal_address("11755").residential_address("100011").address_code("100011")
                .city("IKEJA").state("LAGOS")
                .build();
    }

    @Test
    void leavesGoodDataAlone() {
        NaicomPolicyDto policy = NaicomPolicyDto.builder().naicom_product(NaicomProduct.AUTO).customer(goodCustomer()).build();

        assertEquals(List.of(), defaults.apply(policy));
        assertEquals("+2348023637671", policy.getCustomer().getPhone_number());
        assertEquals("LAGOS", policy.getCustomer().getState());
    }

    @Test
    void defaultsInvalidContactDetails() {
        ClientRequestDto customer = goodCustomer().toBuilder()
                .phone_number("08031234567/08051234567").email_address("info@leadway").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.CASUALTY).customer(customer).build());

        assertEquals("7080627000", customer.getPhone_number());
        assertEquals("insure@leadway.com", customer.getEmail_address());
    }

    @Test
    void fillsNamesFromEachOther() {
        ClientRequestDto customer = goodCustomer().toBuilder().first_name(null).last_name("n/a").name("Saipem Contracting").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.MISCELLANEOUS).customer(customer).build());

        assertEquals("Saipem Contracting", customer.getFirst_name());
        assertEquals("Saipem Contracting", customer.getLast_name());
    }

    @Test
    void defaultsMiscAddressWhenPostCodeInvalid() {
        ClientRequestDto customer = goodCustomer().toBuilder().address_code("12 Allen Avenue").postal_address("PMB 1").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.MISCELLANEOUS).customer(customer).build());

        assertEquals("100218", customer.getAddress_code());
        assertEquals("121/123 Funso Williams Avenue, Iponri", customer.getPostal_address());
    }

    @Test
    void defaultsAutoAddressWhenPostCodeMissing() {
        ClientRequestDto customer = goodCustomer().toBuilder().postal_address("").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.AUTO).customer(customer).build());

        assertEquals("100218", customer.getPostal_address());
        assertEquals("121/123 Funso Williams Avenue, Iponri", customer.getResidential_address());
    }

    @Test
    void defaultsUnknownStateAndItsCity() {
        ClientRequestDto customer = goodCustomer().toBuilder().state("IKEJA").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.AUTO).customer(customer).build());

        assertEquals("Lagos", customer.getState());
        assertEquals("Surulere", customer.getCity());
    }

    @Test
    void dropsStateSuffix() {
        ClientRequestDto customer = goodCustomer().toBuilder().state("Akwa-Ibom State").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.AUTO).customer(customer).build());

        assertEquals("Akwa Ibom", customer.getState());
        assertEquals("IKEJA", customer.getCity());
    }

    @Test
    void defaultsBuildingVesselAndVehicleDetails() {
        NaicomBuildingAttributesDto building = new NaicomBuildingAttributesDto();
        NaicomPolicyDto fire = NaicomPolicyDto.builder().naicom_product(NaicomProduct.FIRE).building_details(building).build();
        defaults.apply(fire);
        assertEquals("Surulere", building.getBuilding_city());
        assertEquals("Lagos", building.getBuilding_state());
        assertEquals("202", building.getBuilding_door_number());
        assertEquals("100218", building.getBuilding_post_code());

        NaicomInsuredInfoDto vessel = new NaicomInsuredInfoDto();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.MARINE).insured_info(List.of(vessel)).build());
        assertEquals("Pirate 2", vessel.getVessel_name());
        assertEquals("AC0008", vessel.getVessel_reg_no());
        assertEquals("Boat", vessel.getVessel_type());
        assertEquals("SCC", vessel.getVessel_model());

        NaicomInsuredInfoDto vehicle = NaicomInsuredInfoDto.builder().year_of_manufacture("20O5").build();
        defaults.apply(NaicomPolicyDto.builder().naicom_product(NaicomProduct.AUTO).insured_info(List.of(vehicle)).build());
        assertEquals("2000", vehicle.getYear_of_manufacture());
    }

    @Test
    void defaultsEngineeringContractorAndPostCodes() {
        NaicomPolicyDto policy = NaicomPolicyDto.builder().naicom_product(NaicomProduct.ENGINEERING)
                .customer(goodCustomer().toBuilder().address_code(null).build()).contractor_name(" ").build();
        List<String> applied = defaults.apply(policy);

        assertEquals("PATIENCE OKAFOR", policy.getContractor_name());
        assertEquals("100218", policy.getCustomer().getAddress_code());
        assertEquals("100218", policy.getPost_code());
        assertTrue(applied.contains("contractor_name"));
    }
}
