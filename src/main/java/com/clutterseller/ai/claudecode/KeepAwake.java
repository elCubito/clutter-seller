package com.clutterseller.ai.claudecode;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps Windows from falling asleep in the middle of the work that the owner started from the phone. Does nothing on
 * other systems.
 */
final class KeepAwake {

	private static final Logger log = LoggerFactory.getLogger(KeepAwake.class);

	/** ES_SYSTEM_REQUIRED: starts counting the idle time again, as if somebody used the computer. */
	private static final int SYSTEM_REQUIRED = 1;

	/** Null when it is not available. */
	private static final MethodHandle SET_THREAD_EXECUTION_STATE = find();

	private KeepAwake() {
	}

	/** To be repeated more often than the computer falls asleep. */
	static void touch() {
		if (SET_THREAD_EXECUTION_STATE == null) {
			return;
		}
		try {
			int ignored = (int) SET_THREAD_EXECUTION_STATE.invokeExact(SYSTEM_REQUIRED);
		}
		catch (Throwable e) {
			log.warn("Cannot keep the computer awake", e);
		}
	}

	private static MethodHandle find() {
		if (!System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")) {
			return null;
		}
		try {
			return SymbolLookup.libraryLookup("kernel32", Arena.global())
					.find("SetThreadExecutionState")
					.map(address -> Linker.nativeLinker().downcallHandle(address,
							FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)))
					.orElse(null);
		}
		catch (RuntimeException e) {
			log.warn("Cannot keep the computer awake", e);
			return null;
		}
	}

}
