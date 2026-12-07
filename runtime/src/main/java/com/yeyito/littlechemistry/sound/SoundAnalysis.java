package com.yeyito.littlechemistry.sound;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What a model that cannot hear needs to judge a rendered sound: levels, a loudness envelope, spectral balance,
 * a pitch/note track, onsets, and the loop seam as text, plus a waveform + spectrogram image and a WAV file.
 */
public final class SoundAnalysis {
	private static final int SR = SoundRecipe.SAMPLE_RATE;
	private static final String BARS = " ▁▂▃▄▅▆▇█";

	private SoundAnalysis() {
	}

	/** A held note or glide: its median frequency, and where it starts and ends. */
	public record PitchEvent(double start, double length, double frequency, double startHz, double endHz) {
		public boolean glide() {
			return Math.abs(midi(endHz) - midi(startHz)) >= 1.5;
		}

		public String describe() {
			String name = glide() ? NoteSequence.noteName(startHz) + "->" + NoteSequence.noteName(endHz)
					: NoteSequence.noteName(frequency);
			return String.format(Locale.ROOT, "%.2f %s %.2f", start, name, length);
		}
	}

	private static double median(double[] values, int from, int to) {
		double[] copy = java.util.Arrays.copyOfRange(values, from, to);
		java.util.Arrays.sort(copy);
		return copy[copy.length / 2];
	}

	public record Report(double seconds, double peakDb, double rmsDb, double centroidHz, double rolloffHz,
			double[] bandShares, double[] envelopeDb, double envelopeStep, double attackSeconds, double decaySeconds,
			List<PitchEvent> pitches, double pitchedShare, List<Double> onsets, double seamJump, String text) {
	}

	public static Report analyze(float[] samples, boolean loop) {
		int n = samples.length;
		double seconds = (double) n / SR;
		double peak = 0, sumSquares = 0;
		for (float sample : samples) {
			peak = Math.max(peak, Math.abs(sample));
			sumSquares += (double) sample * sample;
		}
		double rms = Math.sqrt(sumSquares / Math.max(1, n));
		double peakDb = db(peak);
		double rmsDb = db(rms);

		int bins = (int) Math.max(8, Math.min(48, Math.ceil(seconds / 0.05)));
		double step = seconds / bins;
		double[] envelope = new double[bins];
		for (int b = 0; b < bins; b++) {
			int from = (int) (b * step * SR);
			int to = Math.min(n, (int) ((b + 1) * step * SR));
			double s = 0;
			for (int i = from; i < to; i++) s += (double) samples[i] * samples[i];
			envelope[b] = db(Math.sqrt(s / Math.max(1, to - from)));
		}
		// Attack/decay from 10 ms RMS frames.
		int frame = SR / 100;
		int frames = Math.max(1, n / frame);
		double[] fine = new double[frames];
		int loudest = 0;
		for (int f = 0; f < frames; f++) {
			double s = 0;
			for (int i = f * frame; i < Math.min(n, (f + 1) * frame); i++) s += (double) samples[i] * samples[i];
			fine[f] = Math.sqrt(s / frame);
			if (fine[f] > fine[loudest]) loudest = f;
		}
		double attack = 0;
		for (int f = 0; f <= loudest; f++) {
			if (fine[f] >= fine[loudest] * 0.9) {
				attack = f * 0.01;
				break;
			}
		}
		double decay = -1;
		for (int f = loudest; f < frames; f++) {
			if (fine[f] <= fine[loudest] * 0.1) {
				decay = (f - loudest) * 0.01;
				break;
			}
		}

		// Spectrum: averaged 4096-point power spectra over up to 64 windows.
		int size = 4096;
		double[] power = new double[size / 2];
		int windows = Math.max(1, Math.min(64, (n - size) / (size / 2) + 1));
		double hop = n > size ? (double) (n - size) / Math.max(1, windows - 1) : 0;
		double[] re = new double[size];
		double[] im = new double[size];
		for (int w = 0; w < windows; w++) {
			int offset = (int) (w * hop);
			for (int i = 0; i < size; i++) {
				int index = offset + i;
				re[i] = index < n ? samples[index] * hann(i, size) : 0;
				im[i] = 0;
			}
			fft(re, im, false);
			for (int k = 0; k < size / 2; k++) power[k] += re[k] * re[k] + im[k] * im[k];
		}
		double total = 0, weighted = 0;
		double[] edges = {150, 500, 2000, 6000};
		double[] bands = new double[5];
		for (int k = 1; k < size / 2; k++) {
			double hz = (double) k * SR / size;
			total += power[k];
			weighted += power[k] * hz;
			int band = 0;
			while (band < edges.length && hz >= edges[band]) band++;
			bands[band] += power[k];
		}
		double centroid = total > 0 ? weighted / total : 0;
		double rolloff = 0, running = 0;
		for (int k = 1; k < size / 2; k++) {
			running += power[k];
			if (running >= total * 0.85) {
				rolloff = (double) k * SR / size;
				break;
			}
		}
		for (int b = 0; b < bands.length; b++) bands[b] = total > 0 ? bands[b] / total : 0;

		PitchTrack track = pitchTrack(samples);
		List<Double> onsets = onsets(samples);
		double seam = loop && n > 130 ? seamRatio(samples) : 0;

		StringBuilder text = new StringBuilder();
		text.append(String.format(Locale.ROOT, "%.2f s%s, peak %.1f dBFS, RMS %.1f dBFS (crest %.1f dB)%n", seconds,
				loop ? " loop" : "", peakDb, rmsDb, peakDb - rmsDb));
		text.append(String.format(Locale.ROOT, "loudness every %.0f ms (-48..0 dB): |%s|%n", step * 1000,
				sparkline(envelope)));
		text.append(String.format(Locale.ROOT, "attack %.2f s to the loudest point at %.2f s; %s%n", attack,
				loudest * 0.01, decay < 0 ? "never falls 20 dB below it" : String.format(Locale.ROOT,
						"falls 20 dB below it %.2f s later", decay)));
		text.append(String.format(Locale.ROOT,
				"spectrum: centroid %.0f Hz (%s), 85%% of energy below %.0f Hz; energy <150 Hz %d%%, 150-500 %d%%, "
						+ "500-2k %d%%, 2k-6k %d%%, >6k %d%%%n", centroid, timbre(centroid), rolloff,
				pct(bands[0]), pct(bands[1]), pct(bands[2]), pct(bands[3]), pct(bands[4])));
		if (track.events().isEmpty()) {
			text.append("pitch: unpitched (noise-like, inharmonic, or too short)\n");
		} else {
			text.append(String.format(Locale.ROOT, "pitch: %d%% of the sound is pitched; ", pct(track.pitchedShare())));
			text.append("loudest pitch (start s, note or glide, length s): ");
			int shown = 0;
			for (PitchEvent event : track.events()) {
				if (shown++ >= 64) {
					text.append(" ... (").append(track.events().size() - 64).append(" more)");
					break;
				}
				if (shown > 1) text.append(", ");
				text.append(event.describe());
			}
			text.append('\n');
		}
		if (onsets.isEmpty()) {
			text.append("onsets: none detected (smooth)\n");
		} else {
			text.append("onsets at s: ");
			for (int i = 0; i < Math.min(48, onsets.size()); i++) {
				if (i > 0) text.append(", ");
				text.append(String.format(Locale.ROOT, "%.2f", onsets.get(i)));
			}
			if (onsets.size() > 48) text.append(" ... (").append(onsets.size()).append(" total)");
			text.append('\n');
		}
		if (loop) {
			text.append(String.format(Locale.ROOT, "loop seam: jump %.1fx the usual sample step (%s), loudness end "
					+ "%.1f dB vs start %.1f dB%n", seam, seam < 4 ? "seamless" : "audible click", envelope[bins - 1],
					envelope[0]));
		}
		return new Report(seconds, peakDb, rmsDb, centroid, rolloff, bands, envelope, step, attack, decay,
				track.events(), track.pitchedShare(), onsets, seam, text.toString());
	}

	/** The step across the loop seam relative to the RMS sample-to-sample step on either side of it. */
	private static double seamRatio(float[] samples) {
		int n = samples.length;
		double squares = 0;
		int count = 0;
		for (int i = 1; i < 64; i++) {
			double head = samples[i] - samples[i - 1];
			double tail = samples[n - i] - samples[n - i - 1];
			squares += head * head + tail * tail;
			count += 2;
		}
		double typical = Math.sqrt(squares / count);
		double jump = Math.abs(samples[0] - samples[n - 1]);
		return typical < 1e-6 ? (jump < 1e-4 ? 0 : 100) : jump / typical;
	}

	private static String timbre(double centroid) {
		if (centroid < 300) return "deep, muffled";
		if (centroid < 900) return "warm, low";
		if (centroid < 2500) return "mid, present";
		if (centroid < 5000) return "bright";
		return "very bright, hissy";
	}

	private static int pct(double share) {
		return (int) Math.round(share * 100);
	}

	private static String sparkline(double[] db) {
		StringBuilder line = new StringBuilder();
		for (double value : db) {
			double level = Math.max(0, Math.min(1, (value + 48) / 48));
			line.append(BARS.charAt((int) Math.round(level * (BARS.length() - 1))));
		}
		return line.toString();
	}

	static double db(double amplitude) {
		return amplitude <= 1e-9 ? -180 : 20 * Math.log10(amplitude);
	}

	private record PitchTrack(List<PitchEvent> events, double pitchedShare, double[] frameHz, double frameStep) {
	}

	/**
	 * Dominant pitch per 93 ms window (23 ms hop): the strongest spectral peak between 40 Hz and 5 kHz when it stands
	 * well above the spectrum around it, moved down to a subharmonic that is also strong (so a harmonic-rich tone
	 * reports its fundamental). In a chord this follows the loudest note, which is usually the melody.
	 */
	private static PitchTrack pitchTrack(float[] samples) {
		int size = 4096;
		int hopSize = 1024;
		int n = samples.length;
		int count = n < size / 2 ? 0 : Math.max(1, (n - size) / hopSize + 1);
		double[] hz = new double[count];
		double[] re = new double[size];
		double[] im = new double[size];
		double[] magnitude = new double[size / 2];
		int low = (int) Math.ceil(40.0 * size / SR);
		int high = (int) Math.floor(5000.0 * size / SR);
		int pitched = 0;
		for (int f = 0; f < count; f++) {
			int offset = f * hopSize;
			double energy = 0;
			for (int i = 0; i < size; i++) {
				int index = offset + i;
				re[i] = index < n ? samples[index] * hann(i, size) : 0;
				im[i] = 0;
				energy += re[i] * re[i];
			}
			if (energy < 1e-3) continue;
			fft(re, im, false);
			double sum = 0;
			int best = -1;
			for (int k = 0; k < size / 2; k++) {
				magnitude[k] = Math.sqrt(re[k] * re[k] + im[k] * im[k]);
				if (k >= low && k <= high) {
					sum += magnitude[k];
					if (best < 0 || magnitude[k] > magnitude[best]) best = k;
				}
			}
			double mean = sum / (high - low + 1);
			if (best < 0 || magnitude[best] < mean * 12) continue;
			int chosen = best;
			for (int divisor = 4; divisor >= 2; divisor--) {
				int candidate = (int) Math.round((double) best / divisor);
				if (candidate < low) continue;
				int peak = candidate;
				for (int k = Math.max(low, candidate - 2); k <= Math.min(high, candidate + 2); k++) {
					if (magnitude[k] > magnitude[peak]) peak = k;
				}
				if (magnitude[peak] >= magnitude[best] * 0.35 && magnitude[peak] > mean * 8) {
					chosen = peak;
					break;
				}
			}
			double a = Math.log(magnitude[chosen - 1] + 1e-12);
			double b = Math.log(magnitude[chosen] + 1e-12);
			double c = Math.log(magnitude[chosen + 1] + 1e-12);
			double denominator = a - 2 * b + c;
			double shift = denominator == 0 ? 0 : 0.5 * (a - c) / denominator;
			hz[f] = (chosen + Math.max(-0.5, Math.min(0.5, shift))) * SR / size;
			pitched++;
		}
		List<PitchEvent> events = new ArrayList<>();
		double frameStep = (double) hopSize / SR;
		int f = 0;
		while (f < count) {
			if (hz[f] <= 0) {
				f++;
				continue;
			}
			int start = f;
			f++;
			// Steps under a semitone per 23 ms frame continue the same event (a held note or a glide).
			while (f < count && hz[f] > 0 && Math.abs(midi(hz[f]) - midi(hz[f - 1])) < 0.9) f++;
			int length = f - start;
			if (length >= 2 || count < 4) {
				double first = hz[start];
				double last = hz[f - 1];
				events.add(new PitchEvent(start * frameStep, length * frameStep, median(hz, start, f), first, last));
			}
		}
		return new PitchTrack(events, count == 0 ? 0 : (double) pitched / count, hz, frameStep);
	}

	static double midi(double hz) {
		return 69 + 12 * Math.log(hz / 440.0) / Math.log(2);
	}

	/**
	 * Onsets: a 10 ms frame at least 6 dB louder than the quietest of the previous 30 ms, or a spectral-flux peak well
	 * above the median (a new note without a loudness jump); local maxima, at most one per 50 ms.
	 */
	private static List<Double> onsets(float[] samples) {
		int hopSize = 441;
		int size = 1024;
		int n = samples.length;
		int count = n < size ? 0 : (n - size) / hopSize + 1;
		double[] level = new double[count];
		double[] flux = new double[count];
		double[] previous = new double[size / 2];
		double[] re = new double[size];
		double[] im = new double[size];
		for (int f = 0; f < count; f++) {
			double squares = 0;
			for (int i = 0; i < size; i++) {
				double sample = samples[f * hopSize + i];
				squares += sample * sample;
				re[i] = sample * hann(i, size);
				im[i] = 0;
			}
			level[f] = db(Math.sqrt(squares / size));
			fft(re, im, false);
			double sum = 0;
			for (int k = 1; k < size / 2; k++) {
				double magnitude = Math.sqrt(re[k] * re[k] + im[k] * im[k]);
				double rise = magnitude - previous[k];
				if (rise > 0) sum += rise;
				previous[k] = magnitude;
			}
			flux[f] = sum;
		}
		double[] sortedFlux = flux.clone();
		java.util.Arrays.sort(sortedFlux);
		double medianFlux = count == 0 ? 0 : sortedFlux[count / 2];
		double maxFlux = count == 0 ? 0 : sortedFlux[count - 1];
		double[] strength = new double[count];
		for (int f = 1; f < count; f++) {
			double floor = level[f - 1];
			for (int k = Math.max(0, f - 3); k < f; k++) floor = Math.min(floor, level[k]);
			double rise = level[f] > -60 ? level[f] - floor : 0;
			double fluxScore = medianFlux > 0 && flux[f] > maxFlux * 0.25 ? flux[f] / medianFlux : 0;
			strength[f] = Math.max(rise / 6.0, fluxScore / 4.0);
		}
		List<Double> onsets = new ArrayList<>();
		double last = -1;
		for (int f = 1; f < count; f++) {
			if (strength[f] < 1) continue;
			if (f + 1 < count && strength[f + 1] > strength[f]) continue;
			if (strength[f - 1] > strength[f]) continue;
			double time = (double) f * hopSize / SR;
			if (time - last >= 0.05) {
				onsets.add(time);
				last = time;
			}
		}
		return onsets;
	}

	private static double hann(int i, int size) {
		return 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (size - 1));
	}

	/** In-place radix-2 FFT; the inverse is unscaled. */
	static void fft(double[] re, double[] im, boolean inverse) {
		int n = re.length;
		for (int i = 1, j = 0; i < n; i++) {
			int bit = n >> 1;
			for (; (j & bit) != 0; bit >>= 1) j ^= bit;
			j ^= bit;
			if (i < j) {
				double t = re[i]; re[i] = re[j]; re[j] = t;
				t = im[i]; im[i] = im[j]; im[j] = t;
			}
		}
		for (int length = 2; length <= n; length <<= 1) {
			double angle = 2 * Math.PI / length * (inverse ? 1 : -1);
			double wr = Math.cos(angle), wi = Math.sin(angle);
			for (int i = 0; i < n; i += length) {
				double cr = 1, ci = 0;
				for (int k = 0; k < length / 2; k++) {
					int a = i + k, b = a + length / 2;
					double xr = re[b] * cr - im[b] * ci;
					double xi = re[b] * ci + im[b] * cr;
					re[b] = re[a] - xr;
					im[b] = im[a] - xi;
					re[a] += xr;
					im[a] += xi;
					double next = cr * wr - ci * wi;
					ci = cr * wi + ci * wr;
					cr = next;
				}
			}
		}
	}

	// ------------------------------------------------------------------------------------------------------------
	// Files

	/** A 16-bit mono PCM WAV of the samples. */
	public static byte[] wav(float[] samples) {
		byte[] pcm = SoundSynth.toPcm16(samples);
		ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
		header.put("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).putInt(36 + pcm.length)
				.put("WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII))
				.put("fmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1)
				.putShort((short) 1).putInt(SR).putInt(SR * 2).putShort((short) 2).putShort((short) 16)
				.put("data".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).putInt(pcm.length);
		ByteArrayOutputStream out = new ByteArrayOutputStream(44 + pcm.length);
		out.writeBytes(header.array());
		out.writeBytes(pcm);
		return out.toByteArray();
	}

	/** Waveform (top), loudness, and a log-frequency spectrogram with note-name and pitch-track overlays. */
	public static BufferedImage image(String title, float[] samples, Report report) {
		int width = 1000;
		int left = 56;
		int plotWidth = width - left - 12;
		int headerHeight = 34;
		int waveHeight = 110;
		int spectrumHeight = 300;
		int footer = 26;
		int height = headerHeight + waveHeight + 10 + spectrumHeight + footer;
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(18, 18, 22));
		g.fillRect(0, 0, width, height);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
		g.setColor(Color.WHITE);
		g.drawString(title, 8, 16);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
		g.setColor(new Color(190, 190, 200));
		g.drawString(String.format(Locale.ROOT, "%.2f s   peak %.1f dBFS   RMS %.1f dBFS   centroid %.0f Hz",
				report.seconds(), report.peakDb(), report.rmsDb(), report.centroidHz()), 8, 30);

		int n = samples.length;
		// Waveform min/max per column with the RMS envelope.
		int waveTop = headerHeight;
		int mid = waveTop + waveHeight / 2;
		g.setColor(new Color(30, 30, 38));
		g.fillRect(left, waveTop, plotWidth, waveHeight);
		g.setColor(new Color(60, 60, 72));
		g.drawLine(left, mid, left + plotWidth, mid);
		for (int x = 0; x < plotWidth; x++) {
			int from = (int) ((long) x * n / plotWidth);
			int to = Math.max(from + 1, (int) ((long) (x + 1) * n / plotWidth));
			float min = 0, max = 0;
			double squares = 0;
			for (int i = from; i < Math.min(n, to); i++) {
				min = Math.min(min, samples[i]);
				max = Math.max(max, samples[i]);
				squares += (double) samples[i] * samples[i];
			}
			double rms = Math.sqrt(squares / Math.max(1, to - from));
			g.setColor(new Color(90, 160, 230));
			g.drawLine(left + x, mid - (int) (max * waveHeight / 2), left + x, mid - (int) (min * waveHeight / 2));
			g.setColor(new Color(240, 200, 90));
			int r = (int) (rms * waveHeight / 2);
			g.drawLine(left + x, mid - r, left + x, mid - r);
			g.drawLine(left + x, mid + r, left + x, mid + r);
		}
		g.setColor(new Color(150, 150, 160));
		g.drawString("wave", 8, mid + 4);

		// Spectrogram.
		int top = waveTop + waveHeight + 10;
		double minHz = 30, maxHz = 18_000;
		int size = 2048;
		double[] re = new double[size];
		double[] im = new double[size];
		double[][] columns = new double[plotWidth][];
		double maxDb = -200;
		for (int x = 0; x < plotWidth; x++) {
			int center = (int) ((x + 0.5) * n / plotWidth);
			int offset = center - size / 2;
			for (int i = 0; i < size; i++) {
				int index = offset + i;
				re[i] = index >= 0 && index < n ? samples[index] * hann(i, size) : 0;
				im[i] = 0;
			}
			fft(re, im, false);
			double[] column = new double[spectrumHeight];
			for (int y = 0; y < spectrumHeight; y++) {
				double frac0 = 1 - (double) (y + 1) / spectrumHeight;
				double frac1 = 1 - (double) y / spectrumHeight;
				double hz0 = minHz * Math.pow(maxHz / minHz, frac0);
				double hz1 = minHz * Math.pow(maxHz / minHz, frac1);
				int k0 = Math.max(1, (int) Math.floor(hz0 * size / SR));
				int k1 = Math.max(k0, (int) Math.ceil(hz1 * size / SR));
				double p = 0;
				for (int k = k0; k <= Math.min(size / 2 - 1, k1); k++) p = Math.max(p, re[k] * re[k] + im[k] * im[k]);
				column[y] = 10 * Math.log10(p + 1e-12);
				maxDb = Math.max(maxDb, column[y]);
			}
			columns[x] = column;
		}
		for (int x = 0; x < plotWidth; x++) {
			for (int y = 0; y < spectrumHeight; y++) {
				double level = Math.max(0, Math.min(1, (columns[x][y] - (maxDb - 80)) / 80));
				image.setRGB(left + x, top + y, inferno(level));
			}
		}
		g.setColor(new Color(200, 200, 210));
		g.setStroke(new BasicStroke(1));
		for (double hz : new double[] {50, 100, 200, 500, 1000, 2000, 5000, 10_000}) {
			int y = top + (int) ((1 - Math.log(hz / minHz) / Math.log(maxHz / minHz)) * spectrumHeight);
			g.drawLine(left - 4, y, left, y);
			g.drawString(hz >= 1000 ? (int) (hz / 1000) + "k" : Integer.toString((int) hz), 8, y + 4);
		}
		// Pitch track overlay.
		g.setColor(new Color(80, 255, 140));
		for (PitchEvent event : report.pitches()) {
			int x0 = left + (int) (event.start() / report.seconds() * plotWidth);
			int x1 = left + (int) ((event.start() + event.length()) / report.seconds() * plotWidth);
			int y = top + (int) ((1 - Math.log(event.frequency() / minHz) / Math.log(maxHz / minHz)) * spectrumHeight);
			g.drawLine(x0, y, Math.max(x0 + 1, x1), y);
			if (x1 - x0 > 22) g.drawString(NoteSequence.noteName(event.frequency()), x0, y - 2);
		}
		g.setColor(new Color(255, 120, 120));
		for (double onset : report.onsets()) {
			int x = left + (int) (onset / report.seconds() * plotWidth);
			g.drawLine(x, top - 6, x, top - 1);
		}
		// Time axis.
		int axis = top + spectrumHeight + 14;
		g.setColor(new Color(190, 190, 200));
		double tick = niceStep(report.seconds() / 10);
		for (double t = 0; t <= report.seconds() + 1e-9; t += tick) {
			int x = left + (int) (t / report.seconds() * plotWidth);
			g.drawLine(x, top + spectrumHeight, x, top + spectrumHeight + 4);
			g.drawString(String.format(Locale.ROOT, tick < 1 ? "%.2fs" : "%.0fs", t), x - 10, axis + 2);
		}
		g.dispose();
		return image;
	}

	private static double niceStep(double raw) {
		double[] steps = {0.01, 0.02, 0.05, 0.1, 0.2, 0.25, 0.5, 1, 2, 5, 10, 15, 30, 60};
		for (double step : steps) if (step >= raw) return step;
		return 60;
	}

	private static int inferno(double v) {
		double[][] stops = {{0, 0, 4}, {40, 11, 84}, {101, 21, 110}, {159, 42, 99}, {212, 72, 66}, {245, 125, 21},
				{250, 193, 39}, {252, 255, 164}};
		double position = v * (stops.length - 1);
		int index = Math.min(stops.length - 2, (int) position);
		double f = position - index;
		int r = (int) (stops[index][0] + (stops[index + 1][0] - stops[index][0]) * f);
		int gr = (int) (stops[index][1] + (stops[index + 1][1] - stops[index][1]) * f);
		int b = (int) (stops[index][2] + (stops[index + 1][2] - stops[index][2]) * f);
		return (r << 16) | (gr << 8) | b;
	}
}
