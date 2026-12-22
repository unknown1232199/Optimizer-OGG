use jni::objects::{JClass, JString};
use jni::sys::jint;
use jni::JNIEnv;
use optivorbis::{OggToOgg, Remuxer};
use std::fs::File;
use std::panic::{catch_unwind, AssertUnwindSafe};

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_unknown_optimizerogg_NativeOptiVorbis_optimize(
    mut env: JNIEnv,
    _class: JClass,
    input_path: JString,
    output_path: JString,
) -> jint {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<(), String> {
        let input: String = env
            .get_string(&input_path)
            .map_err(|error| error.to_string())?
            .into();
        let output: String = env
            .get_string(&output_path)
            .map_err(|error| error.to_string())?
            .into();

        let mut source = File::open(input).map_err(|error| error.to_string())?;
        let mut sink = File::create(output).map_err(|error| error.to_string())?;

        // Defaults preserve Vorbis comment fields while applying lossless stream optimization.
        OggToOgg::new_with_defaults()
            .remux(&mut source, &mut sink)
            .map_err(|error| error.to_string())?;

        Ok(())
    }));

    match result {
        Ok(Ok(())) => 0,
        _ => -1,
    }
}
