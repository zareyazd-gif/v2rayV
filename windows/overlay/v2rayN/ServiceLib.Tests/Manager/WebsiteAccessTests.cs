using Xunit;
using ServiceLib.Models.Dto;
namespace ServiceLib.Tests.Manager;
public class WebsiteAccessTests
{
    [Fact]
    public void ParseDomainsAndRejectBadInput()
    {
        Assert.Equal(new[] { "example.com", "sub.example.org" }, WebsiteAccessPolicy.Parse("https://EXAMPLE.com/a\nsub.example.org"));
        Assert.Null(WebsiteAccessPolicy.Parse("example.com invalid"));
        Assert.Null(WebsiteAccessPolicy.Parse("https://user@example.com"));
        Assert.Null(WebsiteAccessPolicy.Parse("1.2.3.4"));
        Assert.Null(WebsiteAccessPolicy.Parse(""));
    }
    [Theory]
    [InlineData(true, "proxy", "direct")]
    [InlineData(false, "direct", "proxy")]
    public void BuildsOrderedRules(bool include, string first, string rest)
    {
        var rules = WebsiteAccessPolicy.Build(new List<string> { "example.com" }, include);
        Assert.Equal(2, rules.Count);
        Assert.Equal(first, rules[0].OutboundTag);
        Assert.Equal("domain:example.com", Assert.Single(rules[0].Domain!));
        Assert.Equal(rest, rules[1].OutboundTag);
        Assert.Equal("tcp,udp", rules[1].Network);
    }
    [Fact]
    public void FullInstagramUrlExpandsKnownDependenciesOnlyForProxy()
    {
        var hosts = WebsiteAccessPolicy.Parse("https://www.instagram.com/talashams1/?hl=fa")!;
        Assert.Equal("instagram.com", Assert.Single(hosts));
        var rules = WebsiteAccessPolicy.Build(hosts, true);
        Assert.Equal(3, rules.Count);
        Assert.Contains("domain:cdninstagram.com", rules[1].Domain!);
        Assert.Contains("domain:fbcdn.net", rules[1].Domain!);
        Assert.Contains("domain:facebook.net", rules[1].Domain!);
        Assert.All(rules.Take(2), rule => Assert.Equal("proxy", rule.OutboundTag));
        Assert.Equal("direct", rules[2].OutboundTag);
        Assert.Empty(WebsiteAccessPolicy.Dependencies(hosts, false));
        Assert.Equal(2, WebsiteAccessPolicy.Build(hosts, false).Count);
    }

    [Fact]
    public void UnrelatedAndLookalikeDomainsAreNotExpanded()
    {
        Assert.Empty(WebsiteAccessPolicy.Dependencies(["instagram.com.evil.example"], true));
        Assert.Empty(WebsiteAccessPolicy.Dependencies(["notinstagram.com"], true));
        Assert.Empty(WebsiteAccessPolicy.Dependencies(["example.org"], true));
        Assert.Contains("googlevideo.com", WebsiteAccessPolicy.Dependencies(["www.youtube.com"], true));
        Assert.DoesNotContain("instagram.com", WebsiteAccessPolicy.Dependencies(["facebook.com"], true));
    }
}
