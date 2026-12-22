use jni::objects::{JClass, JString};
use jni::sys::jint;
use jni::JNIEnv;
use ogg::{PageParsingOptions, PacketReader};
use optivorbis::{
    OggToOgg, Remuxer, VorbisCommentFieldsAction, VorbisOptimizerSettings,
    VorbisVendorStringAction,
};
use optivorbis::remuxer::ogg_to_ogg::Settings;
use std::fs::File;
use std::io::Write;
use lewton::inside_ogg::OggStreamReader;
use oxivorbis::{Channels, Encoder, Options, Quality, SampleRate};
use std::panic::{catch_unwind, AssertUnwindSafe};

const OK: jint = 0;
const NOT_VORBIS: jint = -1;
const INVALID_OGG: jint = -2;
const MULTIPLE_STREAMS: jint = -3;
const IO_ERROR: jint = -4;
const NATIVE_PANIC: jint = -6;

fn inspect_file(path: &str) -> Result<(), jint> {
    let file = File::open(path).map_err(|_| IO_ERROR)?;
    let mut options = PageParsingOptions::default();
    options.verify_checksum = true;
    let mut reader = PacketReader::new_with_page_parse_opts(file, options);
    let mut serial: Option<u32> = None;
    let mut packet_count = 0usize;

    while let Some(packet) = reader.read_packet().map_err(|_| INVALID_OGG)? {
        if packet.first_in_stream() {
            if serial.is_some() {
                // OptiVorbis drops non-Vorbis logical streams; reject instead.
                return Err(MULTIPLE_STREAMS);
            }
            serial = Some(packet.stream_serial());
            if packet.data.len() < 7 || packet.data[..7] != [1, b'v', b'o', b'r', b'b', b'i', b's'] {
                return Err(NOT_VORBIS);
            }
        } else if serial != Some(packet.stream_serial()) {
            return Err(MULTIPLE_STREAMS);
        }
        packet_count = packet_count.saturating_add(1);
    }

    if packet_count == 0 || serial.is_none() {
        return Err(INVALID_OGG);
    }
    Ok(())
}

fn guarded_inspect(path: &str) -> jint {
    match catch_unwind(AssertUnwindSafe(|| inspect_file(path))) {
        Ok(Ok(())) => OK,
        Ok(Err(code)) => code,
        Err(_) => NATIVE_PANIC,
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_unknown_optimizerogg_NativeOptiVorbis_inspectNative(
    mut env: JNIEnv, _class: JClass, input_path: JString,
) -> jint {
    let path: String = match env.get_string(&input_path) {
        Ok(value) => value.into(),
        Err(_) => return IO_ERROR,
    };
    guarded_inspect(&path)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_unknown_optimizerogg_NativeOptiVorbis_optimize(
    mut env: JNIEnv, _class: JClass, input_path: JString, output_path: JString,
) -> jint {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<(), jint> {
        let input: String = env.get_string(&input_path).map_err(|_| IO_ERROR)?.into();
        let output: String = env.get_string(&output_path).map_err(|_| IO_ERROR)?.into();

        inspect_file(&input)?;
        let mut source = File::open(input).map_err(|_| IO_ERROR)?;
        let mut sink = File::create(output).map_err(|_| IO_ERROR)?;

        let mut settings = VorbisOptimizerSettings::default();
        settings.vendor_string_action = VorbisVendorStringAction::Copy;
        settings.comment_fields_action = VorbisCommentFieldsAction::Copy;
        OggToOgg::new(Settings::default(), settings)
            .remux(&mut source, &mut sink)
            .map_err(|_| INVALID_OGG)?;
        Ok(())
    }));
    match result {
        Ok(Ok(())) => OK,
        Ok(Err(code)) => code,
        Err(_) => NATIVE_PANIC,
    }
}


const NO_AUTO_PROFILE: jint = -7;

fn smart_reencode(input_path: &str, output_path: &str) -> Result<(), jint> {
    inspect_file(input_path)?;

    let input_size = File::open(input_path).map_err(|_| IO_ERROR)?
        .metadata().map_err(|_| IO_ERROR)?.len();

    let mut first = OggStreamReader::new(File::open(input_path).map_err(|_| IO_ERROR)?)
        .map_err(|_| INVALID_OGG)?;
    let sample_rate = first.ident_hdr.audio_sample_rate;
    let channel_count = first.ident_hdr.audio_channels;
    if sample_rate == 0 || channel_count == 0 {
        return Err(INVALID_OGG);
    }
    let channels = channel_count as usize;
    let vendor = first.comment_hdr.vendor.clone();
    let comments = first.comment_hdr.comment_list.clone();

    let mut input_frames: u64 = 0;
    while let Some(packet) = first.read_dec_packet_itl().map_err(|_| INVALID_OGG)? {
        input_frames = input_frames.saturating_add((packet.len() / channels) as u64);
    }
    if input_frames == 0 {
        return Err(INVALID_OGG);
    }

    let average_bitrate = (input_size as u128)
        .saturating_mul(8)
        .saturating_mul(sample_rate as u128)
        / input_frames as u128;

    // Conservative automatic policy: do not re-encode already compact sources.
    let quality = if average_bitrate >= 224_000 { 4.0 }
        else if average_bitrate >= 192_000 { 3.5 }
        else if average_bitrate >= 160_000 { 3.0 }
        else if average_bitrate >= 128_000 { 2.5 }
        else if average_bitrate >= 112_000 { 2.0 }
        else { return Err(NO_AUTO_PROFILE); };

    let rate = SampleRate::new(sample_rate).ok_or(INVALID_OGG)?;
    let channel_layout = Channels::new(channel_count as u16).ok_or(INVALID_OGG)?;
    let mut options = Options::default()
        .with_quality(Quality::new(quality).ok_or(INVALID_OGG)?)
        .with_vendor(vendor.clone());
    for (key, value) in comments.iter() {
        options = options.with_comment(key.clone(), value.clone());
    }

    let mut decoder = OggStreamReader::new(File::open(input_path).map_err(|_| IO_ERROR)?)
        .map_err(|_| INVALID_OGG)?;
    if decoder.ident_hdr.audio_sample_rate != sample_rate
        || decoder.ident_hdr.audio_channels != channel_count
        || decoder.comment_hdr.comment_list != comments
        || decoder.comment_hdr.vendor != vendor
    {
        return Err(INVALID_OGG);
    }

    let mut encoder = Encoder::new(rate, channel_layout, &options);
    let mut output = File::create(output_path).map_err(|_| IO_ERROR)?;
    let mut encoded_frames: u64 = 0;
    while let Some(packet) = decoder.read_dec_packet_itl().map_err(|_| INVALID_OGG)? {
        encoded_frames = encoded_frames.saturating_add((packet.len() / channels) as u64);
        output.write_all(encoder.write(&packet)).map_err(|_| IO_ERROR)?;
    }
    output.write_all(&encoder.finish()).map_err(|_| IO_ERROR)?;
    output.flush().map_err(|_| IO_ERROR)?;
    drop(output);

    if encoded_frames != input_frames {
        return Err(INVALID_OGG);
    }

    let mut check = OggStreamReader::new(File::open(output_path).map_err(|_| IO_ERROR)?)
        .map_err(|_| INVALID_OGG)?;
    if check.ident_hdr.audio_sample_rate != sample_rate
        || check.ident_hdr.audio_channels != channel_count
        || check.comment_hdr.comment_list != comments
        || check.comment_hdr.vendor != vendor
    {
        return Err(INVALID_OGG);
    }
    let mut output_frames: u64 = 0;
    while let Some(packet) = check.read_dec_packet_itl().map_err(|_| INVALID_OGG)? {
        output_frames = output_frames.saturating_add((packet.len() / channels) as u64);
    }
    if output_frames != input_frames {
        return Err(INVALID_OGG);
    }
    Ok(())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_unknown_optimizerogg_NativeOptiVorbis_optimizeSmart(
    mut env: JNIEnv, _class: JClass, input_path: JString, output_path: JString,
) -> jint {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<(), jint> {
        let input: String = env.get_string(&input_path).map_err(|_| IO_ERROR)?.into();
        let output: String = env.get_string(&output_path).map_err(|_| IO_ERROR)?.into();
        smart_reencode(&input, &output)
    }));
    match result {
        Ok(Ok(())) => OK,
        Ok(Err(code)) => code,
        Err(_) => NATIVE_PANIC,
    }
}
