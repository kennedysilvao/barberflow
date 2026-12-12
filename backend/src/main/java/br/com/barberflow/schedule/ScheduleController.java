package br.com.barberflow.schedule;

import br.com.barberflow.schedule.ScheduleService.TimeOffView;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Horários")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class ScheduleController {

    private final ScheduleService schedule;

    public ScheduleController(ScheduleService schedule) {
        this.schedule = schedule;
    }

    @GetMapping("/business-hours")
    @Operation(summary = "Horário de funcionamento (dias ausentes = fechado)")
    public WeekResponse businessHours() {
        return WeekResponse.of(schedule.businessHours());
    }

    @PutMapping("/business-hours")
    @PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
    @Operation(summary = "Substitui o horário de funcionamento da semana")
    public WeekResponse replaceBusinessHours(@Valid @RequestBody WeekRequest req) {
        return WeekResponse.of(schedule.replaceBusinessHours(req.toDays()));
    }

    @GetMapping("/barbers/{barberId}/schedule")
    @Operation(summary = "Jornada semanal do barbeiro, com intervalos (dias ausentes = não atende)")
    public WeekResponse barberSchedule(@PathVariable UUID barberId) {
        return WeekResponse.of(schedule.barberSchedule(barberId));
    }

    @PutMapping("/barbers/{barberId}/schedule")
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Substitui a jornada semanal do barbeiro")
    public WeekResponse replaceBarberSchedule(@PathVariable UUID barberId, @Valid @RequestBody WeekRequest req) {
        return WeekResponse.of(schedule.replaceBarberSchedule(barberId, req.toDays()));
    }

    @GetMapping("/barbers/{barberId}/time-off")
    @Operation(summary = "Folgas em andamento e futuras do barbeiro (hora local da barbearia)")
    public List<TimeOffView> timeOff(@PathVariable UUID barberId) {
        return schedule.timeOff(barberId);
    }

    @PostMapping("/barbers/{barberId}/time-off")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Cadastra uma folga, férias ou ausência (hora local da barbearia)")
    public TimeOffView addTimeOff(@PathVariable UUID barberId, @Valid @RequestBody TimeOffRequest req) {
        return schedule.addTimeOff(barberId, req.startsAt(), req.endsAt(), Normalize.text(req.reason()));
    }

    @DeleteMapping("/barbers/{barberId}/time-off/{timeOffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Remove uma folga")
    public void removeTimeOff(@PathVariable UUID barberId, @PathVariable UUID timeOffId) {
        schedule.removeTimeOff(barberId, timeOffId);
    }

    public record RangeDto(@NotNull(message = "Informe o início.") LocalTime start,
                           @NotNull(message = "Informe o término.") LocalTime end) {
        TimeRange toRange() {
            return new TimeRange(start, end);
        }

        static RangeDto of(TimeRange r) {
            return new RangeDto(r.start(), r.end());
        }
    }

    public record DayDto(@NotNull(message = "Informe o dia.") DayOfWeek weekday,
                         @NotNull(message = "Informe o início.") LocalTime start,
                         @NotNull(message = "Informe o término.") LocalTime end,
                         @Size(max = WeeklySchedules.MAX_BREAKS_PER_DAY) List<@Valid @NotNull RangeDto> breaks) {
        DaySchedule toDay() {
            List<TimeRange> b = breaks == null ? List.of() : breaks.stream().map(RangeDto::toRange).toList();
            return new DaySchedule(weekday, new TimeRange(start, end), b);
        }

        static DayDto of(DaySchedule d) {
            return new DayDto(d.weekday(), d.hours().start(), d.hours().end(),
                    d.breaks().stream().map(RangeDto::of).toList());
        }
    }

    public record WeekRequest(@NotNull @Size(max = 7) List<@Valid @NotNull DayDto> days) {
        List<DaySchedule> toDays() {
            return days.stream().map(DayDto::toDay).toList();
        }
    }

    public record WeekResponse(List<DayDto> days) {
        static WeekResponse of(List<DaySchedule> days) {
            return new WeekResponse(days.stream().map(DayDto::of).toList());
        }
    }

    public record TimeOffRequest(
            @NotNull(message = "Informe o início.") LocalDateTime startsAt,
            @NotNull(message = "Informe o fim.") LocalDateTime endsAt,
            @Size(max = 120, message = "Use no máximo 120 caracteres.") String reason) {}
}
