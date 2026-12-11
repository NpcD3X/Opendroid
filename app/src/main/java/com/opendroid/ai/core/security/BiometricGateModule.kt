package com.opendroid.ai.core.security

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The only production binding of the gate. Tests replace [BiometricGate] with a fake. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BiometricGateModule {

    @Binds
    @Singleton
    abstract fun bindBiometricGate(impl: AndroidBiometricGate): BiometricGate
}
