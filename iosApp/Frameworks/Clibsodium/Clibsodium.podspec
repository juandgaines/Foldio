Pod::Spec.new do |s|
  s.name             = 'Clibsodium'
  s.version          = '1.0.20'
  s.summary          = 'Prebuilt libsodium static XCFramework (vendored from swift-sodium 0.11.0).'
  s.homepage         = 'https://github.com/jedisct1/swift-sodium'
  s.license          = { :type => 'ISC' }
  s.author           = { 'Frank Denis' => 'github@pureftpd.org' }
  s.source           = { :git => 'https://github.com/jedisct1/swift-sodium.git', :tag => '0.11.0' }
  s.ios.deployment_target = '13.0'

  s.vendored_frameworks = 'Clibsodium.xcframework'
  s.preserve_paths      = 'Clibsodium.xcframework'
end
