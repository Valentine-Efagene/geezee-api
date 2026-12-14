package com.geezee.api.geo.web;

import com.geezee.api.geo.service.GeoService;
import com.geezee.api.geo.web.GeoResponses.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/geo")
public class GeoController {
    private final GeoService geo;
    public GeoController(GeoService geo) { this.geo = geo; }

    @GetMapping("{countryCode}/states")
    public States states(@PathVariable String countryCode) { return geo.listStates(countryCode); }

    @GetMapping("{countryCode}/{stateCode}/cities")
    public Cities cities(@PathVariable String countryCode, @PathVariable String stateCode) {
        return geo.listCities(countryCode, stateCode);
    }
}
