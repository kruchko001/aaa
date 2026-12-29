package com.astra.server;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** What the servers of other units ask for. Only they have the key, and the entrance lets nobody through to here. */
@RestController
@RequestMapping("/inside")
class Inside {
    private final Abroad abroad;
    private final Crowd crowd;
    private final Moves moves;
    private final Towns towns;
    private final Alliances alliances;
    private final Recruits recruits;

    Inside(Abroad abroad, Crowd crowd, Moves moves, Towns towns, Alliances alliances, Recruits recruits) {
        this.abroad = abroad;
        this.crowd = crowd;
        this.moves = moves;
        this.towns = towns;
        this.alliances = alliances;
        this.recruits = recruits;
    }

    @GetMapping("/report")
    Crowd.Report report() {
        return crowd.report(towns.best(), alliances.best(false), alliances.best(true));
    }

    @PostMapping("/arrive")
    void arrive(@RequestBody Moves.Package town) {
        moves.arrive(town);
    }

    @PostMapping("/link/look")
    Api.Linked look(@RequestBody Abroad.Asker who, @RequestHeader(Units.HOPS) int hops) {
        return abroad.look(who, hops);
    }

    @PostMapping("/link/use")
    Api.Registered use(@RequestBody Abroad.Asker who, @RequestHeader(Units.HOPS) int hops) {
        return abroad.use(who, hops);
    }

    @GetMapping("/towns/{id}")
    Api.Home visit(@PathVariable long id, @RequestParam boolean war, @RequestHeader(Units.HOPS) int hops) {
        return abroad.visit(id, war, hops);
    }

    @GetMapping("/towns/{id}/era")
    int era(@PathVariable long id, @RequestHeader(Units.HOPS) int hops) {
        return abroad.era(id, hops);
    }

    @PostMapping("/recruits")
    Recruits.Recruiter recruit(@RequestBody Recruits.Newcomer friend, @RequestHeader(Units.HOPS) int hops) {
        return recruits.welcome(friend, hops);
    }

    @GetMapping("/alliances")
    List<Api.AllianceRow> find(@RequestParam String name, @RequestParam int medals, @RequestParam int glory) {
        return alliances.find(0, name, medals, glory);
    }

    @GetMapping("/alliances/taken")
    boolean taken(@RequestParam String name) {
        return alliances.taken(name);
    }

    @GetMapping("/alliances/{id}/door")
    Moves.Door door(@PathVariable long id) {
        return alliances.door(id, moves.format());
    }

    @Configuration
    static class Gate implements WebMvcConfigurer, HandlerInterceptor {
        private final Units units;

        Gate(Units units) {
            this.units = units;
        }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(this).addPathPatterns("/inside/**");
        }

        /** Whoever has not got the key does not even hear that there is anything. */
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (!units.inside(request.getHeader(Units.KEY))) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOTHING_THERE");
            }
            return true;
        }
    }
}
