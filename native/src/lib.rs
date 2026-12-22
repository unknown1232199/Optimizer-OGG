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
