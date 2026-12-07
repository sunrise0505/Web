package edu.campus.venue;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.Principal;
import java.util.Locale;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/profile/avatar")
class ProfileController {
    private static final int AVATAR_SIZE = 256;
    private static final int MAX_IMAGE_BYTES = 20 * 1024 * 1024;
    private final UserRepository users;
    private final UserAvatarRepository avatars;
    private final BookingService bookings;

    ProfileController(UserRepository users, UserAvatarRepository avatars, BookingService bookings) {
        this.users = users;
        this.avatars = avatars;
        this.bookings = bookings;
    }

    @GetMapping
    @Transactional(readOnly = true)
    ResponseEntity<byte[]> avatar(Principal principal) {
        Long userId = bookings.currentUser(principal.getName()).id;
        Optional<UserAvatar> avatar = avatars.findById(userId);
        if (avatar.isEmpty()) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore()).body(avatar.get().image);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    @ResponseStatus(NO_CONTENT)
    void upload(Principal principal, @RequestParam("avatar") MultipartFile file) {
        byte[] image = readAvatar(file);
        AppUser user = lockedUser(principal);
        UserAvatar avatar = avatars.findById(user.id).orElseGet(() -> new UserAvatar(user));
        avatar.image = image;
        avatars.save(avatar);
    }

    @DeleteMapping
    @Transactional
    @ResponseStatus(NO_CONTENT)
    void remove(Principal principal) {
        avatars.deleteById(lockedUser(principal).id);
    }

    private AppUser lockedUser(Principal principal) {
        return users.lockByUsername(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "请重新登录"));
    }

    private static byte[] readAvatar(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择不超过 20 MB 的图片");
        }
        try (var contents = file.getInputStream(); var input = new MemoryCacheImageInputStream(contents)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalidImage();
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) throw invalidImage();
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width > 8000 || height > 8000 || (long) width * height > 40_000_000) {
                    throw new ResponseStatusException(BAD_REQUEST, "图片尺寸不能超过 8000 × 8000，且不能超过 4000 万像素");
                }
                return encodeSquare(reader.read(0));
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw invalidImage();
        }
    }

    private static byte[] encodeSquare(BufferedImage source) throws IOException {
        var target = new BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_RGB);
        int edge = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - edge) / 2, y = (source.getHeight() - edge) / 2;
        var graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, AVATAR_SIZE, AVATAR_SIZE, x, y, x + edge, y + edge, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(target, "jpeg", output)) throw new IOException("JPEG encoder unavailable");
        return output.toByteArray();
    }

    private static ResponseStatusException invalidImage() {
        return new ResponseStatusException(BAD_REQUEST, "请选择有效的 JPG 或 PNG 图片");
    }
}
