// SPDX-License-Identifier: GPL-3.0-or-later
use std::cell::RefCell;

// JNI reads the failure immediately on the same thread. A GL error must not
// overwrite a concurrent import error. Only transmit bounded UTF-8 text.
thread_local! {
    static DETAIL: RefCell<String> = const { RefCell::new(String::new()) };
}

pub fn clear() {
    DETAIL.with(|s| s.borrow_mut().clear());
}

pub fn fail(code: i32, reason: impl std::fmt::Display) -> i32 {
    let message = reason.to_string();
    DETAIL.with(|s| *s.borrow_mut() = message.chars().take(2000).collect());
    code
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn take_detail(out: *mut u8, capacity: usize) -> usize {
    DETAIL.with(|s| {
        let message = s.take();
        if message.len() > capacity { return 0; }
        unsafe { std::ptr::copy_nonoverlapping(message.as_ptr(), out, message.len()) };
        message.len()
    })
}
