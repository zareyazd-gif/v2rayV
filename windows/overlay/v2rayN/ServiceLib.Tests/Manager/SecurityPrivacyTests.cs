using Xunit;
using ServiceLib.Services;
using ServiceLib.Common;
namespace ServiceLib.Tests.Manager;
public class SecurityPrivacyTests
{
    [Fact] public void RejectsInsecureOrCrossOriginRedirects()
    {
        var origin = new Uri("https://example.com/sub");
        Assert.True(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://example.com/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("http://example.com/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://other.example/next")));
        Assert.False(PrivateSubscriptionDownload.SameOrigin(origin, new Uri("https://example.com:8443/next")));
    }
    [Fact] public void SameOriginRedirectCannotChangeEmbeddedCredentials()
    {
        var origin = new Uri("https://user:secret@example.com/sub");
        Assert.True(PrivateSubscriptionDownload.IsAllowedRedirect(origin, new Uri("https://example.com/next")));
        Assert.True(PrivateSubscriptionDownload.IsAllowedRedirect(origin, new Uri("https://user:secret@example.com/next")));
        Assert.False(PrivateSubscriptionDownload.IsAllowedRedirect(origin, new Uri("https://other:secret@example.com/next")));
    }
    [Fact] public void RedactsUrlsAndSecrets()
    {
        var result = Logging.Redact("https://example.com/private?token=secret password=abc");
        Assert.DoesNotContain("example.com", result);
        Assert.DoesNotContain("abc", result);
    }
    [Theory]
    [InlineData("Authorization: Bearer private-value", "private-value")]
    [InlineData("Cookie: session=first-secret; other=second-secret", "second-secret")]
    [InlineData("{\"access_token\":\"json-secret\"}", "json-secret")]
    [InlineData("api-key: secret-key", "secret-key")]
    public void RedactsFullCredentials(string input, string secret)
    {
        Assert.DoesNotContain(secret, Logging.Redact(input));
    }
    [Fact]
    public void PublicProfilesRejectPlaintextAndInsecureTls()
    {
        var p = new ServiceLib.Models.Entities.ProfileItem {
            ConfigType = ServiceLib.Enums.EConfigType.VLESS,
            StreamSecurity = "none"
        };
        Assert.False(AutoModeService.IsPublicProfileSecure(p));
        p.StreamSecurity = "tls";
        Assert.True(AutoModeService.IsPublicProfileSecure(p));
        p.AllowInsecure = "true";
        Assert.False(AutoModeService.IsPublicProfileSecure(p));
        p.AllowInsecure = "";
        p.ConfigType = ServiceLib.Enums.EConfigType.SOCKS;
        Assert.False(AutoModeService.IsPublicProfileSecure(p));
        p.ConfigType = ServiceLib.Enums.EConfigType.VLESS;
        p.Cert = "untrusted certificate";
        Assert.False(AutoModeService.IsPublicProfileSecure(p));
    }
}