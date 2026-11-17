package vn.giaodoan.identity.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.identity.outbox.OutboxEvent;
import vn.giaodoan.identity.outbox.OutboxEventRepository;
import vn.giaodoan.identity.outbox.UserRegisteredPayload;
import vn.giaodoan.identity.user.Role;
import vn.giaodoan.identity.user.RoleCode;
import vn.giaodoan.identity.user.RoleRepository;
import vn.giaodoan.identity.user.User;
import vn.giaodoan.identity.user.UserRepository;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ErrorCode;
import vn.giaodoan.identity.web.FieldError;

/**
 * Đăng ký tài khoản (UC06 giai đoạn 1, UC07 bước tài khoản). Một giao dịch ghi {@code users}, {@code user_roles}
 * và {@code outbox_events}: lỗi ở bất kỳ bước nào hủy cả ba (FR-010, SC-007). Không log thân yêu cầu hay mật khẩu.
 */
@Service
public class RegistrationService {

    static final String EMAIL_CONSTRAINT = "uq_users_email";
    static final String PHONE_CONSTRAINT = "uq_users_phone";

    private static final FieldError EMAIL_TAKEN = new FieldError("email", "Email đã được dùng");
    private static final FieldError PHONE_TAKEN = new FieldError("phone", "Số điện thoại đã được dùng");

    private final RegistrationValidator validator;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PasswordEncoder passwordEncoder;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public RegistrationService(RegistrationValidator validator, UserRepository userRepository,
            RoleRepository roleRepository, OutboxEventRepository outboxEventRepository,
            PasswordEncoder passwordEncoder, JsonMapper jsonMapper, Clock clock) {
        this.validator = validator;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.passwordEncoder = passwordEncoder;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Transactional
    public RegistrationResponse register(RegisterRequest request, RoleCode roleCode) {
        String fullName = InputNormalizer.fullName(request.fullName());
        String email = InputNormalizer.email(request.email());
        String phone = InputNormalizer.phone(request.phone());

        List<FieldError> invalid = validator.validate(fullName, email, phone, request.password());
        if (!invalid.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", invalid);
        }

        // Kiểm tra trước để báo được cả hai trường; ràng buộc duy nhất của DB là lưới an toàn cho yêu cầu song song
        List<FieldError> taken = new ArrayList<>();
        if (userRepository.existsByEmail(email)) {
            taken.add(EMAIL_TAKEN);
        }
        if (userRepository.existsByPhone(phone)) {
            taken.add(PHONE_TAKEN);
        }
        if (!taken.isEmpty()) {
            throw conflict(taken);
        }

        Role role = roleRepository.findByCode(roleCode)
                .orElseThrow(() -> new IllegalStateException("Thiếu vai trò " + roleCode + " trong bảng roles"));
        Instant now = clock.instant();
        User user = User.register(fullName, email, phone, passwordEncoder.encode(request.password()), role, now);
        try {
            user = userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw conflictFrom(e);
        }

        UUID eventId = UUID.randomUUID();
        String payload = jsonMapper.writeValueAsString(
                new UserRegisteredPayload(eventId, user.getId(), user.getEmail(), user.getFullName(), roleCode.name()));
        outboxEventRepository.save(OutboxEvent.userRegistered(eventId, user.getId(), payload, now));

        return new RegistrationResponse(user.getId(), user.getEmail(), user.getFullName(), List.of(roleCode.name()));
    }

    private static ApiException conflict(List<FieldError> errors) {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT, "Email hoặc số điện thoại đã được dùng", errors);
    }

    /** Đổi vi phạm ràng buộc duy nhất của email/số điện thoại thành 409 đúng trường; ràng buộc khác thì ném lại. */
    private static ApiException conflictFrom(DataIntegrityViolationException e) {
        String constraint = violatedConstraint(e);
        if (EMAIL_CONSTRAINT.equals(constraint)) {
            return conflict(List.of(EMAIL_TAKEN));
        }
        if (PHONE_CONSTRAINT.equals(constraint)) {
            return conflict(List.of(PHONE_TAKEN));
        }
        throw e;
    }

    private static String violatedConstraint(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
        }
        return null;
    }
}
