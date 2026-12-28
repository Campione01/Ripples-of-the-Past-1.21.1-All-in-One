package rotp.core.client.sound.resolvebgm;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javax.sound.sampled.AudioFormat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import net.minecraft.client.sounds.AudioStream;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.client.ConfigWidgetRules;

/**
 * The Resolve music: the folder's listing, each decoder giving PCM (a WAV made here, a vanilla OGG read from the local
 * asset index, hand-built silent MPEG-1 Layer III frames), a looping file starting again, the Stand's OST in place of a
 * file that does not decode (silence when there is none, so its channel is freed), the setting saved and read back, and
 * the music hold.
 */
public final class ResolveBgmSmokeTest {
	private ResolveBgmSmokeTest() {}

	public static void main(String[] args) throws Exception {
		Path dir = Files.createTempDirectory("resolve_bgm_test");
		try {
			theFolderListsItsAudioFilesByName(dir.resolve("listing"));
			aSavedNameNeverLeavesTheFolder();
			aPickSaysWhatResolvePlays(dir.resolve("pick"));
			aWavFileGivesItsPcm(dir.resolve("wav"));
			aVanillaOggGivesPcm(dir.resolve("ogg"));
			silentMp3FramesGiveSilentPcm(dir.resolve("mp3"));
			aLoopingFileStartsAgainAtItsEnd(dir.resolve("loop"));
			aFileThatFailsFreesItsChannel(dir.resolve("leak"));
			aFileThatDoesNotDecodePlaysTheStandsOstOnce(dir.resolve("bad"));
			theSettingIsSavedAndReadBack(dir.resolve("settings"));
			theMusicComesBackOnlyWhenTheLastHolderLeaves();
			theRowsAreInTheEffectsSectionWithAPercentVolume();
			aPreviewTheEngineTurnsDownSaysWhy();
		}
		finally {
			try (Stream<Path> paths = Files.walk(dir)) {
				for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
					Files.deleteIfExists(path);
				}
			}
		}
		System.out.println("Resolve music smoke test passed");
	}

	private static void theFolderListsItsAudioFilesByName(Path folder) throws IOException {
		check(ResolveBgmChoice.files(folder).isEmpty(), "no folder, no files, and nothing made");
		check(!Files.exists(folder), "listing does not make the folder");
		Files.createDirectories(folder.resolve("d.ogg"));
		for (String name : List.of("b.OGG", "a.mp3", "C.wav", "notes.txt", "x.flac", ".ogg", "e.Mp3")) {
			Files.write(folder.resolve(name), new byte[] {1});
		}
		List<String> files = ResolveBgmChoice.files(folder);
		check(files.equals(List.of("a.mp3", "b.OGG", "C.wav", "e.Mp3")), "the folder lists " + files);
		List<String> choices = ResolveBgmChoice.choices(files, "gone.ogg");
		check(choices.equals(List.of("STAND_OST", "OFF", "a.mp3", "b.OGG", "C.wav", "e.Mp3", "gone.ogg")),
				"a chosen file that is gone stays offered as it was: " + choices);
		check(ResolveBgmChoice.choices(files, "a.mp3").size() == 6 && ResolveBgmChoice.choices(files, "OFF").size() == 6,
				"a listed file or a fixed choice is offered once");
	}

	private static void aSavedNameNeverLeavesTheFolder() {
		for (String bad : new String[] {"../x.ogg", "a/b.ogg", "a\\b.ogg", "C:x.ogg", "x.txt", ".ogg", "", "tab\t.ogg"}) {
			check(!ResolveBgmChoice.isValid(bad), bad + " is not a choice");
		}
		for (String good : new String[] {"STAND_OST", "OFF", "my song.MP3", "曲.ogg", "a.b.wav"}) {
			check(ResolveBgmChoice.isValid(good), good + " is a choice");
		}
		check(ResolveBgmChoice.formatOf("x.WaV") == ResolveBgmChoice.Format.WAV, "an extension in any case");
	}

	private static void aPickSaysWhatResolvePlays(Path folder) throws IOException {
		Files.createDirectories(folder);
		Files.write(folder.resolve("here.ogg"), new byte[] {1});
		check(ResolveBgmChoice.pick("OFF", folder).kind() == ResolveBgmChoice.Kind.OFF, "off plays nothing");
		check(ResolveBgmChoice.pick("STAND_OST", folder).kind() == ResolveBgmChoice.Kind.STAND_OST, "the Stand's own");
		check(ResolveBgmChoice.pick(null, folder).kind() == ResolveBgmChoice.Kind.STAND_OST, "no setting is the Stand's own");
		ResolveBgmChoice.Pick here = ResolveBgmChoice.pick("here.ogg", folder);
		check(here.kind() == ResolveBgmChoice.Kind.FILE && folder.resolve("here.ogg").equals(here.file()), "a file that is there");
		check(ResolveBgmChoice.pick("gone.ogg", folder).kind() == ResolveBgmChoice.Kind.MISSING, "a file that is not");
		check(ResolveBgmChoice.pick("here.ogg", null).kind() == ResolveBgmChoice.Kind.MISSING, "no folder yet");
		// settings copied from a system whose file names may hold what Windows refuses
		for (String foreign : List.of("theme?.ogg", "a|b.mp3", "\"quoted\".wav", "star*.ogg", "<x>.ogg")) {
			check(ResolveBgmChoice.isValid(foreign), foreign + " stays a choice, as the file may be there on another system");
			ResolveBgmChoice.Pick pick = ResolveBgmChoice.pick(foreign, folder);
			check(pick.kind() == ResolveBgmChoice.Kind.MISSING && foreign.equals(pick.name()), foreign + " is a file that is not here");
		}
	}

	private static void aWavFileGivesItsPcm(Path folder) throws IOException {
		Files.createDirectories(folder);
		byte[] stereo = pcm16(2, 3000);
		Path file = writeWav(folder.resolve("tone.wav"), 2, 8000, 16, stereo);
		AudioStream stream = ResolveBgmStreams.open(file, false);
		try {
			AudioFormat format = stream.getFormat();
			check(format.getChannels() == 2 && format.getSampleRate() == 8000 && format.getSampleSizeInBits() == 16
					&& !format.isBigEndian() && format.getEncoding() == AudioFormat.Encoding.PCM_SIGNED, "16-bit stereo: " + format);
			check(Arrays.equals(readAll(stream, 1000), stereo), "a 16-bit WAV reads back sample for sample");
		}
		finally {
			stream.close();
		}
		byte[] bytes = new byte[400];
		for (int i = 0; i < bytes.length; i++) {
			bytes[i] = (byte) (i % 2 == 0 ? 0xFF : 0x00);
		}
		AudioStream eight = ResolveBgmStreams.open(writeWav(folder.resolve("eight.wav"), 1, 11025, 8, bytes), false);
		try {
			check(eight.getFormat().getSampleSizeInBits() == 16, "an 8-bit WAV plays as 16-bit");
			byte[] read = readAll(eight, 64);
			check(read.length == 800, "each 8-bit sample is one 16-bit sample, not " + read.length / 2);
			ByteBuffer samples = ByteBuffer.wrap(read).order(ByteOrder.LITTLE_ENDIAN);
			check(samples.getShort(0) > 16000 && samples.getShort(2) < -16000, "the loud samples stay loud with their sign");
		}
		finally {
			eight.close();
		}
	}

	private static void aVanillaOggGivesPcm(Path folder) throws IOException {
		Path assets = Path.of(System.getProperty("rotp.assetsRoot",
				Path.of(System.getProperty("user.home"), ".gradle", "caches", "neoformruntime", "assets").toString()));
		Path object = null;
		try (Stream<Path> indexes = Files.list(assets.resolve("indexes"))) {
			for (Path index : indexes.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
				JsonObject objects = JsonParser.parseString(Files.readString(index)).getAsJsonObject().getAsJsonObject("objects");
				if (objects != null && objects.has("minecraft/sounds/random/click.ogg")) {
					String hash = objects.getAsJsonObject("minecraft/sounds/random/click.ogg").get("hash").getAsString();
					object = assets.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
				}
			}
		}
		check(object != null && Files.isRegularFile(object), "the local asset index has no minecraft/sounds/random/click.ogg under " + assets);
		Files.createDirectories(folder);
		Path file = Files.copy(object, folder.resolve("click.ogg"));
		AudioStream stream = ResolveBgmStreams.open(file, false);
		try {
			check(stream.getFormat().getSampleSizeInBits() == 16 && stream.getFormat().getChannels() >= 1, "OGG as 16-bit PCM");
			byte[] pcm = readAll(stream, 4096);
			check(pcm.length > 1000 && pcm.length % (2 * stream.getFormat().getChannels()) == 0, "the click decodes to " + pcm.length + " bytes");
			check(!allZero(pcm), "the click is not silence");
		}
		finally {
			stream.close();
		}
	}

	private static void silentMp3FramesGiveSilentPcm(Path folder) throws IOException {
		Files.createDirectories(folder);
		int frames = 12;
		// MPEG-1 Layer III, no CRC, 128 kbit/s, 44.1 kHz, no padding, mono: 144 * 128000 / 44100 = 417 bytes a frame; the
		// 17 bytes of side information all zero say no Huffman data and no scale factors, so every sample is 0
		byte[] frame = new byte[417];
		frame[0] = (byte) 0xFF;
		frame[1] = (byte) 0xFB;
		frame[2] = (byte) 0x90;
		frame[3] = (byte) 0xC0;
		ByteArrayOutputStream file = new ByteArrayOutputStream();
		for (int i = 0; i < frames; i++) {
			file.write(frame);
		}
		Path mp3 = Files.write(folder.resolve("silence.mp3"), file.toByteArray());
		AudioStream stream = ResolveBgmStreams.open(mp3, false);
		try {
			AudioFormat format = stream.getFormat();
			check(format.getSampleRate() == 44100 && format.getChannels() == 1 && format.getSampleSizeInBits() == 16, "MP3 format " + format);
			byte[] pcm = readAll(stream, 3000);
			check(pcm.length == frames * 1152 * 2, "each frame gives 1152 samples: " + pcm.length + " bytes");
			check(allZero(pcm), "silent frames give silence");
		}
		finally {
			stream.close();
		}
	}

	private static void aLoopingFileStartsAgainAtItsEnd(Path folder) throws IOException {
		Files.createDirectories(folder);
		byte[] mono = pcm16(1, 500);
		Path file = writeWav(folder.resolve("loop.wav"), 1, 8000, 16, mono);
		AudioStream stream = ResolveBgmStreams.open(file, true);
		try {
			ByteArrayOutputStream read = new ByteArrayOutputStream();
			while (read.size() < mono.length * 3) {
				ByteBuffer bytes = stream.read(256);
				check(bytes.hasRemaining(), "a looping file never runs dry");
				byte[] chunk = new byte[bytes.remaining()];
				bytes.get(chunk);
				read.write(chunk);
			}
			byte[] all = read.toByteArray();
			for (int lap = 0; lap < 3; lap++) {
				check(Arrays.equals(Arrays.copyOfRange(all, lap * mono.length, (lap + 1) * mono.length), mono), "lap " + lap + " is the file again");
			}
		}
		finally {
			stream.close();
		}
		Files.delete(file);
		AudioStream once = ResolveBgmStreams.open(writeWav(file, 1, 8000, 16, mono), false);
		try {
			check(readAll(once, 256).length == mono.length, "a file that does not loop ends");
		}
		finally {
			once.close();
		}
	}

	private static void aFileThatDoesNotDecodePlaysTheStandsOstOnce(Path folder) throws Exception {
		Files.createDirectories(folder);
		for (String name : List.of("bad.ogg", "bad.wav", "bad.mp3")) {
			Path bad = Files.writeString(folder.resolve(name), "this is no audio at all", StandardCharsets.UTF_8);
			try {
				ResolveBgmStreams.open(bad, false).close();
				throw new AssertionError(name + " opened as audio");
			}
			catch (IOException expected) {
				// the file is refused, never handed to the engine
			}
			AtomicInteger told = new AtomicInteger();
			AudioStream standOst = new EmptyStream();
			CompletableFuture<AudioStream> played = ResolveBgmStreams.openOr(bad, true, Runnable::run, told::incrementAndGet,
					() -> CompletableFuture.completedFuture(standOst));
			check(played.get() == standOst, name + ": the Stand's OST plays in its place");
			check(told.get() == 1, name + ": the player is told once, not " + told.get());
			CompletableFuture<AudioStream> nothing = ResolveBgmStreams.openOr(bad, true, Runnable::run, told::incrementAndGet, () -> null);
			check(!nothing.isCompletedExceptionally() && !nothing.get().read(4096).hasRemaining(),
					name + ": with no OST of its own it plays silence");
			CompletableFuture<AudioStream> brokenOst = ResolveBgmStreams.openOr(bad, true, Runnable::run, told::incrementAndGet,
					() -> CompletableFuture.failedFuture(new IOException("a resource pack's OST that does not decode")));
			check(!brokenOst.isCompletedExceptionally() && !brokenOst.get().read(4096).hasRemaining(),
					name + ": with a Stand's OST that does not open either it plays silence, so the engine frees the channel");
		}
		AtomicInteger told = new AtomicInteger();
		Path good = writeWav(folder.resolve("good.wav"), 1, 8000, 16, pcm16(1, 100));
		AudioStream played = ResolveBgmStreams.openOr(good, false, Runnable::run, told::incrementAndGet,
				() -> CompletableFuture.completedFuture(new EmptyStream())).get();
		try {
			check(!(played instanceof EmptyStream) && told.get() == 0, "a good file plays itself and says nothing");
		}
		finally {
			played.close();
		}
	}

	private static void aFileThatFailsFreesItsChannel(Path folder) throws Exception {
		// the engine (SoundEngine.play) takes one of its 8 streaming channels at once, but attaches and plays the stream only
		// when the future completes; a channel is given back when its stream has run dry
		Files.createDirectories(folder);
		Path bad = Files.writeString(folder.resolve("broken.ogg"), "this is no audio at all", StandardCharsets.UTF_8);
		AtomicInteger busy = new AtomicInteger();
		for (int attempt = 0; attempt < 9; attempt++) {
			busy.incrementAndGet();
			ResolveBgmStreams.openOr(bad, true, Runnable::run, () -> {}, () -> null).thenAccept(stream -> {
				AudioFormat format = stream.getFormat();
				try {
					if (format.getSampleSizeInBits() == 16 && format.getChannels() == 1 && !format.isBigEndian() && !stream.read(4096).hasRemaining()) {
						busy.decrementAndGet();
					}
					stream.close();
				}
				catch (IOException e) {
					throw new AssertionError(e);
				}
			});
		}
		check(busy.get() == 0, "nine failed plays (a preview pressed again and again) hold " + busy.get() + " channels, not none");
	}

	private static void theSettingIsSavedAndReadBack(Path folder) throws IOException {
		Files.createDirectories(folder);
		Path file = folder.resolve("client_settings.json");
		ClientModSettings.Settings fresh = new ClientModSettings.Settings();
		check(ResolveBgmChoice.STAND_OST.equals(fresh.resolveBgm) && fresh.resolveBgmVolume == 100, "the Stand's own OST at full volume by default");
		String[][] cases = {
				{"{\"resolveBgm\": \"my song.mp3\", \"resolveBgmVolume\": 40}", "my song.mp3", "40"},
				{"{\"resolveBgm\": \"OFF\", \"resolveBgmVolume\": -5}", "OFF", "0"},
				{"{\"resolveBgm\": \"../escape.ogg\", \"resolveBgmVolume\": 250}", "STAND_OST", "100"},
				{"{\"resolveBgm\": \"notes.txt\"}", "STAND_OST", "100"},
				{"{\"resolveBgm\": null}", "STAND_OST", "100"},
				{"{\"resolveBgm\": \"theme.ogg\", \"resolveBgmVolume\": 40.6}", "theme.ogg", "41"},
				{"{\"resolveBgm\": {\"file\": \"a.ogg\"}, \"resolveBgmVolume\": \"loud\"}", "STAND_OST", "100"},
				{"{\"resolveBgm\": [\"a.ogg\"], \"resolveBgmVolume\": 70}", "STAND_OST", "70"},
				{"{\"standExpBar\": true}", "STAND_OST", "100"}};
		for (String[] row : cases) {
			Files.writeString(file, row[0]);
			ClientModSettings.Settings read = ClientModSettings.readDetached(file.toFile());
			check(row[1].equals(read.resolveBgm) && Integer.parseInt(row[2]) == read.resolveBgmVolume,
					row[0] + " reads as " + read.resolveBgm + " at " + read.resolveBgmVolume);
		}
		Files.writeString(file, "{\"resolveBgm\": {\"file\": \"a.ogg\"}, \"resolveBgmVolume\": \"loud\", \"standExpBar\": true}");
		check(ClientModSettings.readDetached(file.toFile()).standExpBar, "a Resolve music value of the wrong kind costs the file nothing else");
		Files.delete(file);
		ClientModSettings.init(file.toFile());
		check(ClientModSettings.getInstance().tryEditSettings(settings -> {
			settings.resolveBgm = "theme.ogg";
			settings.resolveBgmVolume = 55;
		}), "the edit is saved");
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		check(new JsonPrimitive("theme.ogg").equals(saved.get("resolveBgm")) && saved.get("resolveBgmVolume").getAsInt() == 55,
				"the file keeps the choice and the volume: " + saved);
		ClientModSettings.Settings back = ClientModSettings.readDetached(file.toFile());
		check("theme.ogg".equals(back.resolveBgm) && back.resolveBgmVolume == 55, "and reads them back");
		check(folder.resolve(ResolveBgmChoice.FOLDER).equals(ResolveBgmChoice.gameFolder()), "the folder is beside the settings file");
	}

	private static void theMusicComesBackOnlyWhenTheLastHolderLeaves() {
		double[] slider = {0.7};
		List<Double> writes = new ArrayList<>();
		MusicHold hold = new MusicHold(() -> slider[0], value -> {
			slider[0] = value;
			writes.add(value);
		});
		Object ost = new Object();
		Object preview = new Object();
		hold.release(ost);
		check(writes.isEmpty(), "letting go of what was never held writes nothing");
		hold.hold(ost);
		hold.hold(ost);
		check(slider[0] == 0 && writes.size() == 1, "held once, the music is at 0");
		hold.hold(preview);
		hold.release(ost);
		check(slider[0] == 0, "the preview still holds it");
		hold.release(preview);
		check(slider[0] == 0.7, "the last holder gives back the volume the first one found, not " + slider[0]);
		hold.release(preview);
		check(writes.size() == 2, "a second release writes nothing");
	}

	private static void theRowsAreInTheEffectsSectionWithAPercentVolume() {
		ConfigEntry music = new ConfigEntry(ResolveBgmChoice.KEY, "effects", Side.CLIENT, Kind.ENUM, null, new JsonPrimitive("STAND_OST"),
				new JsonPrimitive("a.mp3"), null, null, List.of("STAND_OST", "OFF", "a.mp3"), Restart.NONE, false, null);
		ConfigEntry volume = new ConfigEntry(ResolveBgmChoice.VOLUME_KEY, "effects", Side.CLIENT, Kind.INTEGER, null, new JsonPrimitive(100),
				new JsonPrimitive(40), new Bounds(0, 100), null, List.of(), Restart.NONE, false, null);
		check(ConfigWidgetRules.sections(Side.CLIENT, List.of(music, volume)).stream()
						.anyMatch(section -> section.id().equals("effects") && section.entries().equals(List.of(music, volume))),
				"both rows are in the effects section, the choice first");
		check(ConfigWidgetRules.widgetKind(music) == ConfigWidgetRules.WidgetKind.CYCLE, "the choice cycles");
		check(ConfigWidgetRules.isFileChoice(music, "a.mp3") && !ConfigWidgetRules.isFileChoice(music, "OFF"), "a file is shown by its name");
		check(ConfigWidgetRules.widgetKind(volume) == ConfigWidgetRules.WidgetKind.SLIDER && ConfigWidgetRules.isPercent(volume)
				&& ConfigWidgetRules.valueNumber(volume, new JsonPrimitive(40)).equals("40%"), "the volume is a percent slider");
	}

	// SoundEngine.play turns a sound down without a word; the preview's button would then do nothing at all
	private static void aPreviewTheEngineTurnsDownSaysWhy() {
		check(!ResolveBgmPreview.silent(1.0F, 1.0F, 1.0F) && !ResolveBgmPreview.silent(0.01F, 0.5F, 0.2F), "a preview at any volume is heard");
		check(ResolveBgmPreview.silent(0.0F, 1.0F, 1.0F) && ResolveBgmPreview.silent(1.0F, 0.0F, 1.0F) && ResolveBgmPreview.silent(1.0F, 1.0F, 0.0F),
				"the music's own volume, Master or Jukebox/Note Blocks at 0 leaves it unheard");
		String preview = compactSource("src/main/java/rotp/core/client/sound/resolvebgm/ResolveBgmPreview.java");
		check(preview.contains("elseif(silent(volume,mc.options.getSoundSourceVolume(SoundSource.MASTER),mc.options.getSoundSourceVolume(sound.getSource()))){"
				+ "mutedName=name;}else{failedName=name;}"), "a preview the engine turned down is muted (a volume at 0) or cannot play, never nothing");
		for (String screen : List.of("ConfigRowList", "ClassicConfigScreen")) {
			check(compactSource("src/main/java/rotp/core/config/client/screen/" + screen + ".java").contains("ResolveBgmPreview.muted(chosen,"),
					screen + " says when a preview went unheard");
		}
	}

	private static String compactSource(String path) {
		try {
			return Files.readString(Path.of(path)).replaceAll("\\s+", "");
		}
		catch (IOException unreadable) {
			throw new AssertionError("cannot read " + path, unreadable);
		}
	}

	private static byte[] pcm16(int channels, int frames) {
		ByteBuffer bytes = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
		for (int i = 0; i < frames * channels; i++) {
			bytes.putShort((short) (i * 389 % 60000 - 30000));
		}
		return bytes.array();
	}

	private static Path writeWav(Path file, int channels, int rate, int bits, byte[] data) throws IOException {
		int blockAlign = channels * bits / 8;
		ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
		header.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data.length).put("WAVE".getBytes(StandardCharsets.US_ASCII));
		header.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) channels).putInt(rate)
				.putInt(rate * blockAlign).putShort((short) blockAlign).putShort((short) bits);
		header.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data.length);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(header.array());
		out.write(data);
		return Files.write(file, out.toByteArray());
	}

	private static byte[] readAll(AudioStream stream, int size) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (int reads = 0; reads < 100_000; reads++) {
			ByteBuffer bytes = stream.read(size);
			if (!bytes.hasRemaining()) {
				return out.toByteArray();
			}
			byte[] chunk = new byte[bytes.remaining()];
			bytes.get(chunk);
			out.write(chunk);
		}
		throw new AssertionError("the stream never ended");
	}

	private static boolean allZero(byte[] bytes) {
		for (byte b : bytes) {
			if (b != 0) {
				return false;
			}
		}
		return true;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static final class EmptyStream implements AudioStream {
		@Override
		public AudioFormat getFormat() {
			return new AudioFormat(44100, 16, 1, true, false);
		}

		@Override
		public ByteBuffer read(int size) {
			return ByteBuffer.allocateDirect(0);
		}

		@Override
		public void close() {}
	}
}
